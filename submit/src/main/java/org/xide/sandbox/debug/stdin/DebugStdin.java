package org.xide.sandbox.debug.stdin;

import java.io.IOException;
import java.io.OutputStream;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

import org.xide.sandbox.debug.DebugEvent;
import org.xide.sandbox.debug.DebugIdleInput;

import io.simpleide.dap.DapSession;
import io.simpleide.language.io.Input;

/**
 * Delivers the complete input to a SIMPLE-IDE debuggee and then closes stdin.
 *
 * @since v1.1.0
 * @author BrunoRNS
 */
public final class DebugStdin {

	private static final long INPUT_TIMEOUT_MS = 5_000;

	private DebugStdin() {
	}

	/**
	 * Clears any input left over from an earlier debug session.
	 * @throws InterruptedException when the worker is interrupted
	 */
	public static void clearPending() throws InterruptedException {
		Input input = Input.getInstance();
		while (input.get(0) != null) {
		}
	}

	/**
	 * Sends all input to the debuggee and closes its stdin to deliver EOF.
	 * @param session debug session
	 * @param input complete input
	 * @param events event consumer
	 * @param requestId session id
	 */
	public static void prepare(DapSession session, String input, Consumer<DebugEvent> events, String requestId) {
		String payload = input == null ? "" : input;
		boolean replaced = replaceInput(session, new DebugIdleInput());
		Thread thread = new Thread(() -> {
			Process debuggee = awaitDebuggee(session);
			if (debuggee == null) {
				fallbackInput(session, payload, replaced, events, requestId);
				return;
			}
			try (OutputStream stream = debuggee.getOutputStream()) {
				if (!payload.isEmpty()) {
					stream.write(payload.getBytes(StandardCharsets.UTF_8));
					stream.flush();
				}
			}
			catch (IOException error) {
				events.accept(DebugEvent.error(requestId, "Unable to send input: " + error.getMessage()));
			}
		}, "xide-debug-input");
		thread.setDaemon(true);
		thread.start();
	}

	private static void fallbackInput(DapSession session, String payload, boolean replaced, Consumer<DebugEvent> events,
			String requestId) {
		if (replaced) {
			replaceInput(session, Input.getInstance());
		}
		for (String line : payload.split("\\R", -1)) {
			Input.getInstance().set(line);
		}
		events.accept(DebugEvent.error(requestId,
				"The debug adapter does not expose the debuggee process; stdin EOF cannot be delivered"));
	}

	private static boolean replaceInput(DapSession session, Input input) {
		try {
			Field field = DapSession.class.getDeclaredField("input");
			field.setAccessible(true);
			field.set(session, input);
			return true;
		}
		catch (ReflectiveOperationException | RuntimeException ignored) {
			return false;
		}
	}

	private static Process awaitDebuggee(DapSession session) {
		long deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(INPUT_TIMEOUT_MS);
		while (System.nanoTime() < deadline) {
			Process debuggee = readDebuggee(session);
			if (debuggee != null && debuggee.isAlive()) {
				return debuggee;
			}
			try {
				CountDownLatch nextCheck = new CountDownLatch(1);
				nextCheck.await(50, TimeUnit.MILLISECONDS);
			}
			catch (InterruptedException error) {
				Thread.currentThread().interrupt();
				return null;
			}
		}
		return null;
	}

	private static Process readDebuggee(DapSession session) {
		try {
			Field field = DapSession.class.getDeclaredField("debuggee");
			field.setAccessible(true);
			return (Process) field.get(session);
		}
		catch (ReflectiveOperationException | RuntimeException ignored) {
			return null;
		}
	}

}
