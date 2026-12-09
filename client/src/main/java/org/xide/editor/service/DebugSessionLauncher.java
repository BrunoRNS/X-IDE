package org.xide.editor.service;

import java.util.Map;
import java.util.function.BooleanSupplier;
import java.util.function.LongSupplier;

import com.fasterxml.jackson.databind.JsonNode;

/**
 * Starts a remote debug session and reports whether the request is still owned by the
 * current editor generation.
 *
 * @since v1.1.0
 * @author BrunoRNS
 */
public final class DebugSessionLauncher {

	private static final long START_TIMEOUT_SECONDS = 35;

	private static final String STALE_STOP_MESSAGE = "Could not stop a stale remote debug session";

	private final transient EditorTransport transport;

	private final transient DebugCommandChannel commandChannel;

	private final transient LongSupplier generation;

	private final transient BooleanSupplier closed;

	private final transient BooleanSupplier cancelRequested;

	public DebugSessionLauncher(EditorTransport transport, DebugCommandChannel commandChannel, LongSupplier generation,
			BooleanSupplier closed, BooleanSupplier cancelRequested) {
		this.transport = transport;
		this.commandChannel = commandChannel;
		this.generation = generation;
		this.closed = closed;
		this.cancelRequested = cancelRequested;
	}

	/**
	 * Starts a debug session on the server.
	 * @param request start payload
	 * @param expectedGeneration editor generation that owns this start
	 * @return the start outcome
	 */
	public Result launch(Map<String, Object> request, long expectedGeneration) {
		try {
			JsonNode response = transport.request("/debug", request, START_TIMEOUT_SECONDS);
			if (response == null || response.isNull()) {
				throw new IllegalStateException("The debug server did not return a valid response.");
			}
			String requestId = response.path("requestId").asText(null);
			if (requestId == null || requestId.isBlank()) {
				throw new IllegalStateException("The debug server did not return a session id.");
			}
			if (!"started".equals(response.path("state").asText())) {
				throw new IllegalStateException("The debug server did not start the session.");
			}
			if (closed.getAsBoolean() || expectedGeneration != generation.getAsLong()) {
				commandChannel.stop(requestId, STALE_STOP_MESSAGE);
				return new Ignored();
			}
			if (cancelRequested.getAsBoolean()) {
				commandChannel.stop(requestId, STALE_STOP_MESSAGE);
				return new Cancelled(requestId);
			}
			return new Started(requestId);
		}
		catch (Exception error) {
			return new Failed(error, cancelRequested.getAsBoolean());
		}
	}

	/**
	 * Outcome of a debug start request.
	 */
	public sealed interface Result permits Started, Cancelled, Failed, Ignored {

	}

	/**
	 * Session started successfully.
	 *
	 * @param requestId server-owned debug session id
	 */
	public record Started(String requestId) implements Result {
	}

	/**
	 * Start finished after the user cancelled it.
	 *
	 * @param requestId server-owned debug session id
	 */
	public record Cancelled(String requestId) implements Result {
	}

	/**
	 * Start failed before a session was available.
	 *
	 * @param error reported failure
	 * @param cancelled whether cancellation was requested while starting
	 */
	public record Failed(Throwable error, boolean cancelled) implements Result {
	}

	/**
	 * Session belonged to a closed or stale editor generation.
	 */
	public record Ignored() implements Result {
	}

}
