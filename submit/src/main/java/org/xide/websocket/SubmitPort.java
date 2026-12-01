package org.xide.websocket;

import org.xide.SubmitService;
import org.xide.language.submit.SubmitRequest;
import org.xide.language.submit.SubmitResult;
import org.xide.protocol.SocketMessage;
import org.xide.protocol.SocketMessageCodec;
import org.xide.sockets.annotations.WebSocketController;
import org.xide.sockets.annotations.WebSocketRoute;

/**
 * Worker-side controller for {@code /submit}.
 *
 * <p>
 * The request is executed synchronously on the shared FIFO queue and the handler returns
 * a {@link SubmitResult} with one boolean per subtask, in the requested order.
 *
 * @since v1.1.0
 * @author BrunoRNS
 */
@WebSocketController
public final class SubmitPort {

	/**
	 * Runs a submission.
	 * @param request request frame
	 * @return the structured result
	 * @throws InterruptedException when the worker is interrupted
	 */
	@WebSocketRoute("/submit")
	public SubmitResult submit(SocketMessage request) throws InterruptedException {
		return SubmitService.getInstance().submit(decode(request));
	}

	private static SubmitRequest decode(SocketMessage request) {
		if (request.payload() == null || request.payload().isNull()) {
			throw new IllegalArgumentException("Missing /submit payload");
		}
		return SocketMessageCodec.fromJsonNode(request.payload(), SubmitRequest.class);
	}

}
