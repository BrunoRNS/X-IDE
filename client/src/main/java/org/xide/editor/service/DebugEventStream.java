package org.xide.editor.service;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.function.BiConsumer;
import java.util.function.BooleanSupplier;
import java.util.function.LongSupplier;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.xide.protocol.SocketMessage;

/**
 * Polls {@code /debug/event} for one remote debug session and forwards valid events.
 *
 * @since v1.1.0
 * @author BrunoRNS
 */
public final class DebugEventStream implements AutoCloseable {

	private static final Logger LOGGER = LoggerFactory.getLogger(DebugEventStream.class);

	private final transient EditorTransport transport;

	private final transient LongSupplier generation;

	private final transient BooleanSupplier closed;

	private final transient BiConsumer<DebugEvent, Long> eventSink;

	private final transient BiConsumer<IllegalArgumentException, Long> invalidEventSink;

	private final transient ExecutorService executor = EditorExecutors.newSingleThread("xide-debug-events");

	private transient Future<?> task;

	public DebugEventStream(EditorTransport transport, LongSupplier generation, BooleanSupplier closed,
			BiConsumer<DebugEvent, Long> eventSink, BiConsumer<IllegalArgumentException, Long> invalidEventSink) {
		this.transport = transport;
		this.generation = generation;
		this.closed = closed;
		this.eventSink = eventSink;
		this.invalidEventSink = invalidEventSink;
	}

	/**
	 * Starts polling events for the session.
	 * @param requestId server-owned debug session id
	 * @param expectedGeneration generation that owns the session
	 */
	public void start(String requestId, long expectedGeneration) {
		try {
			task = executor.submit(() -> poll(requestId, expectedGeneration));
		}
		catch (RejectedExecutionException error) {
			LOGGER.debug("Debug event stream is already closed");
		}
	}

	@Override
	public void close() {
		Future<?> current = task;
		if (current != null) {
			current.cancel(true);
		}
		executor.shutdownNow();
	}

	private void poll(String requestId, long expectedGeneration) {
		try {
			while (!closed.getAsBoolean() && expectedGeneration == generation.getAsLong()) {
				SocketMessage message = transport.receive("/debug/event", 1, TimeUnit.SECONDS);
				if (message == null) {
					continue;
				}
				final DebugEvent event;
				try {
					event = DebugEvent.from(message.payload());
				}
				catch (IllegalArgumentException error) {
					LOGGER.error("Invalid remote debug event", error);
					invalidEventSink.accept(error, expectedGeneration);
					continue;
				}
				if (!requestId.equals(event.requestId())) {
					continue;
				}
				eventSink.accept(event, expectedGeneration);
				if (event.terminal()) {
					return;
				}
			}
		}
		catch (InterruptedException error) {
			Thread.currentThread().interrupt();
		}
	}

}
