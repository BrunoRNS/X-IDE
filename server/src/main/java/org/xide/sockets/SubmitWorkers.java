package org.xide.sockets;

import java.lang.reflect.Method;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicReference;
import java.util.logging.Logger;

import jakarta.websocket.CloseReason;
import jakarta.websocket.Session;
import org.glassfish.tyrus.core.TyrusSession;
import org.xide.protocol.SocketMessage;
import org.xide.protocol.SocketMessageCodec;

/**
 * Registry of the isolated submit worker linked to the main server.
 *
 * <p>
 * Only one worker is accepted at a time, and its address is pinned on the first
 * successful ping/pong. The pin is a plain JVM variable: while the Java process is
 * running, no other address is accepted, even if the worker disconnects. Changing the
 * accepted address requires restarting the process. A connection whose address cannot be
 * resolved is rejected, so the pin can never accidentally become a random session id.
 *
 * <p>
 * Requests are correlated by the optional {@code requestId} of the protocol frame; the
 * per-route FIFO is kept only for older workers that do not echo it. Every pending future
 * is failed if the worker disconnects.
 *
 * @since v1.1.0
 * @author BrunoRNS
 */
public final class SubmitWorkers {

	private static final Logger LOGGER = Logger.getLogger(SubmitWorkers.class.getName());

	private static final Map<Session, WorkerInfo> WORKERS = new ConcurrentHashMap<>();

	private static final Map<String, PendingRequest> PENDING = new ConcurrentHashMap<>();

	private static final Map<String, ConcurrentLinkedQueue<String>> PENDING_BY_ROUTE = new ConcurrentHashMap<>();

	private static final Map<String, Session> DEBUG_SESSIONS = new ConcurrentHashMap<>();

	private static final Set<Session> AUTHENTICATED = ConcurrentHashMap.newKeySet();

	private static final AtomicReference<String> PINNED_ADDRESS = new AtomicReference<>();

	private static volatile Map<String, Object> lastStatus = Map.of();

	private SubmitWorkers() {
	}

	/**
	 * Registers a new connection without authenticating it yet.
	 * @param session worker session
	 * @return {@code false} when another address is already pinned, another worker is
	 * active or the address cannot be determined
	 */
	public static boolean register(Session session) {
		if (session == null) {
			return false;
		}
		String address = remoteAddress(session);
		if (address == null) {
			LOGGER.warning("Rejecting submit worker whose remote address cannot be determined");
			close(session, "Submit worker remote address is unavailable");
			return false;
		}
		String pinned = PINNED_ADDRESS.get();
		if (pinned != null && !pinned.equals(address)) {
			LOGGER.warning(() -> "Rejecting submit worker from " + address + "; this process only accepts " + pinned);
			close(session, "Submit worker address is pinned to " + pinned);
			return false;
		}
		Session active = activeSession();
		if (active != null && !active.equals(session)) {
			LOGGER.warning(() -> "Rejecting a second submit worker from " + address + "; already connected: "
					+ remoteAddress(active));
			close(session, "Another submit worker is already connected");
			return false;
		}
		WORKERS.put(session, new WorkerInfo(session, address, System.currentTimeMillis()));
		return true;
	}

	/**
	 * Marks a session as authenticated after a successful ping/pong. The first
	 * authenticated address becomes the only address accepted by this process.
	 * @param session worker session
	 * @return {@code false} when the address does not match the pinned address
	 */
	public static boolean authenticate(Session session) {
		if (session == null || !WORKERS.containsKey(session)) {
			return false;
		}
		String address = remoteAddress(session);
		if (address == null) {
			close(session, "Submit worker remote address is unavailable");
			unregister(session);
			return false;
		}
		String pinned = PINNED_ADDRESS.updateAndGet(existing -> existing == null ? address : existing);
		if (!pinned.equals(address)) {
			LOGGER.warning(() -> "Rejecting submit worker from " + address + "; pinned address is " + pinned);
			close(session, "Submit worker address is pinned to " + pinned);
			unregister(session);
			return false;
		}
		AUTHENTICATED.add(session);
		LOGGER.info(() -> "Submit worker authenticated from " + address);
		return true;
	}

	/**
	 * Removes a worker and fails every pending request.
	 * @param session worker session
	 */
	public static void unregister(Session session) {
		if (session == null) {
			return;
		}
		boolean known = WORKERS.remove(session) != null;
		known = AUTHENTICATED.remove(session) || known;
		if (!known) {
			return;
		}
		failPending("Submit worker disconnected");
		DEBUG_SESSIONS.clear();
	}

	/**
	 * Reports whether at least one authenticated worker is connected.
	 * @return {@code true} when a worker can receive requests
	 */
	public static boolean hasWorker() {
		return activeSession() != null;
	}

	/**
	 * Sends a correlated JSON request to the worker and waits for the matching response.
	 * @param route route of the request and of the response
	 * @param payload request payload, serialized to JSON
	 * @param timeoutMs maximum time to wait for the response
	 * @return the response frame
	 * @throws IllegalStateException when no worker is connected or it fails
	 */
	public static SocketMessage request(String route, Object payload, long timeoutMs) {
		Session session = activeSession();
		if (session == null) {
			throw new IllegalStateException("Nenhum worker de submissão conectado");
		}
		String requestId = UUID.randomUUID().toString();
		PendingRequest pending = new PendingRequest(route, new CompletableFuture<>());
		PENDING.put(requestId, pending);
		PENDING_BY_ROUTE.computeIfAbsent(route, key -> new ConcurrentLinkedQueue<>()).add(requestId);
		try {
			synchronized (session) {
				session.getBasicRemote()
					.sendText(SocketMessageCodec.encode(SocketMessage.text(route, payload, requestId)));
			}
			return pending.future().get(Math.max(1, timeoutMs), TimeUnit.MILLISECONDS);
		}
		catch (TimeoutException error) {
			drop(requestId, pending);
			throw new IllegalStateException("O worker de submissão não respondeu a " + route);
		}
		catch (InterruptedException error) {
			drop(requestId, pending);
			Thread.currentThread().interrupt();
			throw new IllegalStateException("Interrompido enquanto esperava a resposta do worker", error);
		}
		catch (ExecutionException error) {
			drop(requestId, pending);
			throw new IllegalStateException(
					error.getCause() == null ? error.getMessage() : error.getCause().getMessage(), error.getCause());
		}
		catch (Exception error) {
			drop(requestId, pending);
			throw new IllegalStateException("Falha ao enviar a requisição ao worker: " + error.getMessage(), error);
		}
	}

	/**
	 * Completes the pending future of a worker response, preferably by {@code requestId}
	 * and, for older workers, by the per-route FIFO. Error payloads fail the future so
	 * the student receives an {@code /error} frame instead of a fake success.
	 * @param response response frame sent by the worker
	 */
	public static void complete(SocketMessage response) {
		if (response == null) {
			return;
		}
		String requestId = response.requestId();
		PendingRequest pending = requestId == null ? null : PENDING.remove(requestId);
		if (pending != null) {
			removeFromRouteQueue(pending.route(), requestId);
		}
		else {
			ConcurrentLinkedQueue<String> ids = PENDING_BY_ROUTE.get(response.route());
			String queued = ids == null ? null : ids.poll();
			pending = queued == null ? null : PENDING.remove(queued);
		}
		if (pending == null) {
			LOGGER.fine(() -> "Dropping an unmatched worker response for " + response.route());
			return;
		}
		String error = errorMessage(response);
		if (error != null) {
			pending.future().completeExceptionally(new IllegalStateException(error));
		}
		else {
			pending.future().complete(response);
		}
	}

	private static String errorMessage(SocketMessage response) {
		var payload = response.payload();
		if (payload == null || !payload.isObject()) {
			return null;
		}
		var error = payload.get("error");
		return error == null || error.isNull() ? null : error.asText();
	}

	private static void drop(String requestId, PendingRequest pending) {
		PENDING.remove(requestId);
		removeFromRouteQueue(pending.route(), requestId);
	}

	private static void removeFromRouteQueue(String route, String requestId) {
		ConcurrentLinkedQueue<String> ids = PENDING_BY_ROUTE.get(route);
		if (ids != null) {
			ids.remove(requestId);
		}
	}

	/**
	 * Stores the last status reported by the worker.
	 * @param status status payload
	 */
	public static void updateStatus(SocketMessage status) {
		if (status == null || status.payload() == null || status.payload().isNull()) {
			return;
		}
		try {
			Map<?, ?> parsed = SocketMessageCodec.fromJsonNode(status.payload(), Map.class);
			Map<String, Object> copy = new java.util.HashMap<>();
			parsed.forEach((key, value) -> copy.put(String.valueOf(key), value));
			lastStatus = Map.copyOf(copy);
		}
		catch (RuntimeException error) {
			LOGGER.fine(() -> "Ignoring malformed worker status: " + error.getMessage());
		}
	}

	/**
	 * Registers the student session that owns a debug request id. Ids are always
	 * generated by the server, so a student cannot claim another student's session.
	 * @param requestId debug correlation id
	 * @param session student session
	 */
	public static void registerDebug(String requestId, Session session) {
		if (requestId != null && session != null) {
			DEBUG_SESSIONS.put(requestId, session);
		}
	}

	/**
	 * Removes a debug correlation.
	 * @param requestId debug correlation id
	 */
	public static void unregisterDebug(String requestId) {
		if (requestId != null) {
			DEBUG_SESSIONS.remove(requestId);
		}
	}

	/**
	 * Checks that the student session owns the debug request before forwarding a control
	 * command or subscribing to events.
	 * @param requestId debug correlation id
	 * @param session student session
	 * @return {@code true} when this session started the session
	 */
	public static boolean ownsDebug(String requestId, Session session) {
		return requestId != null && session != null && session.equals(DEBUG_SESSIONS.get(requestId));
	}

	/**
	 * Forwards a debug event only to the student session that started the request.
	 * @param event worker event frame
	 */
	public static void forwardDebugEvent(SocketMessage event) {
		if (event == null || event.payload() == null) {
			return;
		}
		var payload = event.payload();
		String requestId = payload.path("requestId").asText(null);
		Session student = requestId == null ? null : DEBUG_SESSIONS.get(requestId);
		if (student == null) {
			return;
		}
		try {
			synchronized (student) {
				student.getBasicRemote().sendText(SocketMessageCodec.encode(event));
			}
		}
		catch (Exception error) {
			LOGGER.fine(() -> "Unable to forward a debug event: " + error.getMessage());
		}
		boolean terminal = payload.path("terminal").asBoolean(false);
		if (terminal) {
			DEBUG_SESSIONS.remove(requestId);
		}
	}

	/**
	 * Returns the single address pinned by this process, or {@code null} before login.
	 */
	static String pinnedAddress() {
		return PINNED_ADDRESS.get();
	}

	/** Resets the registry; used by tests so global state does not leak between cases. */
	static void reset() {
		WORKERS.clear();
		PENDING.clear();
		PENDING_BY_ROUTE.clear();
		DEBUG_SESSIONS.clear();
		AUTHENTICATED.clear();
		PINNED_ADDRESS.set(null);
		lastStatus = Map.of();
	}

	private static Session activeSession() {
		WorkerInfo oldest = null;
		for (WorkerInfo info : WORKERS.values()) {
			if (!info.session().isOpen() || !AUTHENTICATED.contains(info.session())) {
				continue;
			}
			if (oldest == null || info.connectedAt() < oldest.connectedAt()) {
				oldest = info;
			}
		}
		return oldest == null ? null : oldest.session();
	}

	private static void failPending(String message) {
		for (PendingRequest pending : PENDING.values()) {
			pending.future().completeExceptionally(new IllegalStateException(message));
		}
		PENDING.clear();
		PENDING_BY_ROUTE.clear();
	}

	/**
	 * Resolves the real peer address (Tyrus exposes it on the session implementation).
	 * There is deliberately no session-id fallback: pinning a random id would make
	 * reconnects impossible and silently disable the single-IP guarantee.
	 */
	private static String remoteAddress(Session session) {
		Object configured = session.getUserProperties().get("remoteAddress");
		if (configured != null && !configured.toString().isBlank()) {
			return configured.toString().trim();
		}
		if (session instanceof TyrusSession tyrusSession) {
			String address = tyrusSession.getRemoteAddr();
			if (address != null && !address.isBlank()) {
				return address.trim();
			}
		}
		try {
			Method method = session.getClass().getMethod("getRemoteAddr");
			Object value = method.invoke(session);
			if (value != null && !value.toString().isBlank()) {
				return value.toString().trim();
			}
		}
		catch (ReflectiveOperationException | RuntimeException ignored) {
			// Another WebSocket container may not expose the remote address.
		}
		return null;
	}

	private static void close(Session session, String reason) {
		try {
			session.close(new CloseReason(CloseReason.CloseCodes.VIOLATED_POLICY, reason));
		}
		catch (Exception ignored) {
			// The session may already be closed.
		}
	}

	/** One in-flight worker call. */
	private record PendingRequest(String route, CompletableFuture<SocketMessage> future) {
	}

	/**
	 * Connected worker metadata.
	 *
	 * @since v1.1.0
	 * @author BrunoRNS
	 */
	private record WorkerInfo(Session session, String address, long connectedAt) {
	}

}
