package org.xide.sockets;

import java.lang.reflect.Method;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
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
import org.xide.protocol.SocketMessage;
import org.xide.protocol.SocketMessageCodec;

/**
 * Registry of the isolated submit worker linked to the main server.
 *
 * <p>
 * Only one worker is accepted at a time, and its IP is pinned on the first successful
 * ping/pong. The pin is a plain JVM variable: while the Java process is running, no other
 * IP is accepted, even if the worker disconnects. Changing the accepted IP requires
 * restarting the process.
 *
 * <p>
 * The protocol frame has no request id, so submit/test responses are correlated by route.
 * Callers are serialized by
 * {@link org.xide.sockets.controllers.submission.SandboxController}, and every pending
 * future is failed if the worker disconnects.
 *
 * @since v1.1.0
 * @author BrunoRNS
 */
public final class SubmitWorkers {

	private static final Logger LOGGER = Logger.getLogger(SubmitWorkers.class.getName());

	private static final Map<Session, WorkerInfo> WORKERS = new ConcurrentHashMap<>();

	private static final Map<String, ConcurrentLinkedQueue<CompletableFuture<SocketMessage>>> PENDING = new ConcurrentHashMap<>();

	private static final Map<String, Session> DEBUG_SESSIONS = new ConcurrentHashMap<>();

	private static final Set<Session> AUTHENTICATED = ConcurrentHashMap.newKeySet();

	private static final AtomicReference<String> PINNED_ADDRESS = new AtomicReference<>();

	private static volatile Map<String, Object> lastStatus = Map.of();

	private SubmitWorkers() {
	}

	/**
	 * Registers a new connection without authenticating it yet.
	 * @param session worker session
	 * @return {@code false} when another IP is already pinned or another worker is active
	 */
	public static boolean register(Session session) {
		if (session == null) {
			return false;
		}
		String pinned = PINNED_ADDRESS.get();
		String address = remoteAddress(session);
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
	 * Sends a JSON request to the worker and waits for the response on the same route.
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
		CompletableFuture<SocketMessage> future = new CompletableFuture<>();
		pending(route).add(future);
		try {
			synchronized (session) {
				session.getBasicRemote().sendText(SocketMessageCodec.encode(SocketMessage.text(route, payload)));
			}
			return future.get(Math.max(1, timeoutMs), TimeUnit.MILLISECONDS);
		}
		catch (TimeoutException error) {
			pending(route).remove(future);
			throw new IllegalStateException("O worker de submissão não respondeu a " + route);
		}
		catch (InterruptedException error) {
			pending(route).remove(future);
			Thread.currentThread().interrupt();
			throw new IllegalStateException("Interrompido enquanto esperava a resposta do worker", error);
		}
		catch (ExecutionException error) {
			pending(route).remove(future);
			throw new IllegalStateException(
					error.getCause() == null ? error.getMessage() : error.getCause().getMessage(), error.getCause());
		}
		catch (Exception error) {
			pending(route).remove(future);
			throw new IllegalStateException("Falha ao enviar a requisição ao worker: " + error.getMessage(), error);
		}
	}

	/**
	 * Completes the oldest pending future waiting on the response route.
	 * @param response response frame sent by the worker
	 */
	public static void complete(SocketMessage response) {
		ConcurrentLinkedQueue<CompletableFuture<SocketMessage>> queue = PENDING.get(response.route());
		CompletableFuture<SocketMessage> future = queue == null ? null : queue.poll();
		if (future != null) {
			future.complete(response);
		}
		else {
			LOGGER.fine(() -> "Dropping an unmatched worker response for " + response.route());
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
	 * Returns the last status reported by the worker.
	 * @return the status payload, empty when the worker never reported one
	 */
	public static Map<String, Object> lastStatus() {
		return lastStatus;
	}

	/**
	 * Registers the student session that owns a debug request id.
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

	private static ConcurrentLinkedQueue<CompletableFuture<SocketMessage>> pending(String route) {
		return PENDING.computeIfAbsent(route, key -> new ConcurrentLinkedQueue<>());
	}

	private static void failPending(String message) {
		PENDING.values().forEach(queue -> {
			CompletableFuture<SocketMessage> future;
			while ((future = queue.poll()) != null) {
				future.completeExceptionally(new IllegalStateException(message));
			}
		});
	}

	private static String remoteAddress(Session session) {
		try {
			Method method = session.getClass().getMethod("getRemoteAddr");
			Object value = method.invoke(session);
			if (value != null) {
				return value.toString();
			}
		}
		catch (ReflectiveOperationException | RuntimeException ignored) {
			// The container may not expose the remote address.
		}
		Object fallback = session.getUserProperties().get("remoteAddress");
		return fallback == null ? session.getId() : fallback.toString();
	}

	private static void close(Session session, String reason) {
		try {
			session.close(new CloseReason(CloseReason.CloseCodes.VIOLATED_POLICY, reason));
		}
		catch (Exception ignored) {
			// The session may already be closed.
		}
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
