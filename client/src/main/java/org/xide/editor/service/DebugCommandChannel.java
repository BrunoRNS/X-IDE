package org.xide.editor.service;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import com.fasterxml.jackson.databind.JsonNode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Sends control commands and fire-and-forget stop requests to a remote debug session.
 *
 * @since v1.1.0
 * @author BrunoRNS
 */
public final class DebugCommandChannel {

	private static final Logger LOGGER = LoggerFactory.getLogger(DebugCommandChannel.class);

	private static final long CONTROL_TIMEOUT_SECONDS = 10;

	private static final long STOP_WAIT_SECONDS = 5;

	private final transient EditorTransport transport;

	public DebugCommandChannel(EditorTransport transport) {
		this.transport = transport;
	}

	/**
	 * Sends one control command and returns the server response.
	 * @param requestId server-owned debug session id
	 * @param action SIMPLE-IDE debug action
	 * @return the control response
	 * @throws Exception when the request fails or times out
	 */
	public JsonNode control(String requestId, String action) throws Exception {
		return transport.request("/debug/control", ExecutionRequestFactory.debugControl(requestId, action),
				CONTROL_TIMEOUT_SECONDS);
	}

	/**
	 * Requests that the server stop a debug session without waiting on the UI thread.
	 * @param requestId server-owned debug session id
	 * @param errorMessage message logged when the request cannot be delivered
	 */
	public void stop(String requestId, String errorMessage) {
		final Future<Void> request;
		try {
			request = transport.send("/debug/control", ExecutionRequestFactory.debugControl(requestId, "stop"));
		}
		catch (Exception error) {
			LOGGER.error(errorMessage, error);
			return;
		}
		CompletableFuture.runAsync(() -> {
			try {
				request.get(STOP_WAIT_SECONDS, TimeUnit.SECONDS);
			}
			catch (InterruptedException error) {
				Thread.currentThread().interrupt();
				LOGGER.error(errorMessage, error);
			}
			catch (ExecutionException | TimeoutException error) {
				LOGGER.error(errorMessage, error);
			}
		});
	}

}
