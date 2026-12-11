package org.xide.websocket;

import org.xide.WorkerFeature;
import org.xide.WorkerService;
import org.xide.language.test.TestRequest;
import org.xide.language.test.TestResult;
import org.xide.language.test.TestRunner;
import org.xide.protocol.SocketMessage;
import org.xide.protocol.SocketMessageCodec;
import org.xide.sockets.annotations.WebSocketController;
import org.xide.sockets.annotations.WebSocketRoute;

/**
 * Worker-side controller for {@code /test}.
 *
 * <p>
 * The program runs once with the complete input and the handler returns the structured
 * {@link TestResult} when it finishes or the timeout expires. The request enters the
 * shared worker queue, so it never runs in parallel with another execution.
 *
 * @since v1.1.0
 * @author BrunoRNS
 */
@WebSocketController
public final class TestPort implements WorkerFeature {

	/**
	 * Role name that enables this feature.
	 * @return {@code test}
	 */
	@Override
	public String role() {
		return "test";
	}

	/**
	 * Runs a test.
	 * @param request request frame
	 * @return the structured result
	 * @throws InterruptedException when the worker is interrupted
	 */
	@WebSocketRoute("/test")
	public TestResult test(SocketMessage request) throws InterruptedException {
		TestRequest decoded = decode(request);
		WorkerService service = WorkerService.getInstance();
		return service.submit(() -> new TestRunner(service.config()).run(decoded));
	}

	private static TestRequest decode(SocketMessage request) {
		if (request.payload() == null || request.payload().isNull()) {
			throw new IllegalArgumentException("Missing /test payload");
		}
		return SocketMessageCodec.fromJsonNode(request.payload(), TestRequest.class);
	}

}
