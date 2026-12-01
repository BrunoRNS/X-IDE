package org.xide.websocket;

import org.xide.SubmitService;
import org.xide.language.test.TestRequest;
import org.xide.language.test.TestResult;
import org.xide.protocol.SocketMessage;
import org.xide.protocol.SocketMessageCodec;
import org.xide.sockets.annotations.WebSocketController;
import org.xide.sockets.annotations.WebSocketRoute;

/**
 * Worker-side controller for {@code /test}.
 *
 * <p>
 * The program runs once with the complete input and the handler returns the structured
 * {@link TestResult} when it finishes or the timeout expires.
 *
 * @since v1.1.0
 * @author BrunoRNS
 */
@WebSocketController
public final class TestPort {

	/**
	 * Runs a test.
	 * @param request request frame
	 * @return the structured result
	 * @throws InterruptedException when the worker is interrupted
	 */
	@WebSocketRoute("/test")
	public TestResult test(SocketMessage request) throws InterruptedException {
		return SubmitService.getInstance().test(decode(request));
	}

	private static TestRequest decode(SocketMessage request) {
		if (request.payload() == null || request.payload().isNull()) {
			throw new IllegalArgumentException("Missing /test payload");
		}
		return SocketMessageCodec.fromJsonNode(request.payload(), TestRequest.class);
	}

}
