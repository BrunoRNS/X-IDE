package org.xide.websocket;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.xide.WorkerFeature;
import org.xide.WorkerService;
import org.xide.language.debug.DebugControl;
import org.xide.language.debug.DebugRequest;
import org.xide.language.debug.DebugRunner;
import org.xide.protocol.SocketMessage;
import org.xide.protocol.SocketMessageCodec;
import org.xide.sandbox.debug.DebugSessions;
import org.xide.sockets.annotations.WebSocketController;
import org.xide.sockets.annotations.WebSocketRoute;

/**
 * Worker-side controller for {@code /debug} and {@code /debug/control}.
 *
 * <p>
 * Starting a session enqueues it on the shared worker runtime and returns a JSON
 * acknowledgement immediately; state and output events are pushed separately through
 * {@code /debug/event}. Control commands apply the SIMPLE-IDE step/resume/pause
 * operations to the running session.
 *
 * @since v1.1.0
 * @author BrunoRNS
 */
@WebSocketController
public final class DebugPort implements WorkerFeature {

	/**
	 * Starts a debug session.
	 * @param request request frame
	 * @return the acknowledgement with {@code state} and {@code requestId}
	 * @throws InterruptedException when the worker is interrupted while enqueueing
	 */
	@WebSocketRoute("/debug")
	public Map<String, Object> debug(SocketMessage request) throws InterruptedException {
		DebugRequest decoded = decode(request);
		String requestId = decoded.requestId();
		if (requestId == null || requestId.isBlank()) {
			requestId = UUID.randomUUID().toString();
			decoded = withId(decoded, requestId);
		}
		DebugRequest resolved = decoded;
		WorkerService service = WorkerService.getInstance();
		service.enqueue(() -> {
			new DebugRunner(service.config()).run(resolved, event -> service.sendEvent("/debug/event", event));
			return null;
		});
		return Map.of("state", "started", "requestId", requestId);
	}

	/**
	 * Applies a debug control command.
	 * @param request request frame
	 * @return whether the action was applied
	 */
	@WebSocketRoute("/debug/control")
	public Map<String, Object> control(SocketMessage request) {
		if (request.payload() == null || request.payload().isNull()) {
			throw new IllegalArgumentException("Missing /debug/control payload");
		}
		DebugControl control = SocketMessageCodec.fromJsonNode(request.payload(), DebugControl.class);
		if (control == null || control.requestId() == null || control.requestId().isBlank()) {
			throw new IllegalArgumentException("/debug/control requires a requestId");
		}
		return Map.of("ok", DebugSessions.getInstance().control(control));
	}

	@Override
	public String role() {
		return "debug";
	}

	@Override
	public Map<String, Object> status() {
		return Map.of("debugEnabled", WorkerService.getInstance().config().debugEnabled());
	}

	@Override
	public void close() {
		DebugSessions.getInstance().closeAll();
	}

	private static DebugRequest decode(SocketMessage request) {
		if (request.payload() == null || request.payload().isNull()) {
			throw new IllegalArgumentException("Missing /debug payload");
		}
		return SocketMessageCodec.fromJsonNode(request.payload(), DebugRequest.class);
	}

	private static DebugRequest withId(DebugRequest request, String requestId) {
		List<Integer> breakpoints = request.breakpoints();
		return new DebugRequest(request.language(), request.fileName(), request.code(), request.input(), breakpoints,
				request.timeoutMs(), requestId);
	}

}
