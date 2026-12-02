package org.xide.websocket;

import org.xide.WorkerFeature;
import org.xide.WorkerService;
import org.xide.language.submit.SubmitRequest;
import org.xide.language.submit.SubmitResult;
import org.xide.language.submit.SubmitRunner;
import org.xide.protocol.SocketMessage;
import org.xide.protocol.SocketMessageCodec;
import org.xide.sockets.annotations.WebSocketController;
import org.xide.sockets.annotations.WebSocketRoute;

/**
 * Worker-side controller for {@code /submit}.
 *
 * <p>
 * The request is executed synchronously on the shared FIFO queue and the handler returns
 * a {@link SubmitResult} with one boolean per subtask, in the requested order. The route
 * belongs to the {@code submit} feature and is only registered when that role is enabled.
 *
 * @since v1.1.0
 * @author BrunoRNS
 */
@WebSocketController
public final class SubmitPort implements WorkerFeature {

	/**
	 * Role name used by {@code SUBMIT_ROLES} to enable this feature.
	 * @return {@code submit}
	 */
	@Override
	public String role() {
		return "submit";
	}

	/**
	 * Runs a submission.
	 * @param request request frame
	 * @return the structured result
	 * @throws InterruptedException when the worker is interrupted
	 */
	@WebSocketRoute("/submit")
	public SubmitResult submit(SocketMessage request) throws InterruptedException {
		SubmitRequest decoded = decode(request);
		WorkerService service = WorkerService.getInstance();
		return service.submit(() -> new SubmitRunner(service.config()).run(decoded));
	}

	private static SubmitRequest decode(SocketMessage request) {
		if (request.payload() == null || request.payload().isNull()) {
			throw new IllegalArgumentException("Missing /submit payload");
		}
		return SocketMessageCodec.fromJsonNode(request.payload(), SubmitRequest.class);
	}

}
