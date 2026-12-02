package org.xide.sandbox;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;

/**
 * Runs one process synchronously with the submission I/O contract.
 *
 * <p>
 * Standard input is delivered all at once and the stream is closed immediately
 * afterwards, so the program always observes EOF instead of waiting for an interactive
 * prompt. Standard output and standard error are merged and captured until the process
 * exits or the timeout expires; on timeout the process tree is killed and the partial
 * output is returned. Output is capped so a malicious program cannot exhaust the worker
 * heap.
 *
 * @since v1.1.0
 * @author BrunoRNS
 */
public final class ProcessRunner {

	/**
	 * The JVM prints this notice when a toolchain is configured through an environment
	 * variable. It is not program output and must not corrupt the submission result.
	 */
	private static final Pattern JVM_OPTION_NOTICE = Pattern
		.compile("(?m)^(?:NOTE: )?Picked up (?:JAVA_TOOL_OPTIONS|_JAVA_OPTIONS|JDK_JAVA_OPTIONS):.*(?:\\R|$)");

	private final int maxOutputBytes;

	/**
	 * Creates a runner.
	 * @param maxOutputBytes maximum number of bytes retained from one process
	 */
	public ProcessRunner(int maxOutputBytes) {
		this.maxOutputBytes = Math.max(1_024, maxOutputBytes);
	}

	/**
	 * Runs a command.
	 * @param command command and arguments
	 * @param workingDirectory working directory
	 * @param input complete standard input, may be empty
	 * @param timeoutMs timeout in milliseconds
	 * @param environment extra environment variables
	 * @return the captured outcome
	 * @throws InterruptedException when the caller is interrupted while waiting
	 */
	public ProcessOutcome run(List<String> command, Path workingDirectory, String input, long timeoutMs,
			Map<String, String> environment) throws InterruptedException {
		long startedAt = System.nanoTime();
		ProcessBuilder builder = new ProcessBuilder(command);
		builder.directory(workingDirectory.toFile());
		builder.redirectErrorStream(true);
		// Never inherit the worker environment: it contains the worker token and TLS
		// material. Callers pass an explicit minimal environment instead.
		builder.environment().clear();
		builder.environment().putAll(environment);
		Process process;
		try {
			process = builder.start();
		}
		catch (IOException error) {
			return new ProcessOutcome("Unable to start the program: " + error.getMessage(), -1, false, false,
					elapsedMs(startedAt));
		}

		OutputCollector collector = new OutputCollector(process.getInputStream(), maxOutputBytes);
		Thread reader = new Thread(collector, "xide-submit-output");
		reader.setDaemon(true);
		reader.start();

		Thread writer = new Thread(() -> writeInput(process.getOutputStream(), input), "xide-submit-input");
		writer.setDaemon(true);
		writer.start();

		boolean finished;
		try {
			finished = process.waitFor(Math.max(1, timeoutMs), TimeUnit.MILLISECONDS);
		}
		catch (InterruptedException error) {
			destroy(process);
			throw error;
		}
		if (!finished) {
			destroy(process);
			try {
				process.waitFor(2, TimeUnit.SECONDS);
			}
			catch (InterruptedException error) {
				Thread.currentThread().interrupt();
			}
		}

		join(reader);
		join(writer);

		int exitCode = -1;
		try {
			exitCode = process.exitValue();
		}
		catch (IllegalThreadStateException ignored) {
			// The process is still dying after a forced kill.
		}
		return new ProcessOutcome(collector.output(), exitCode, !finished, collector.truncated(), elapsedMs(startedAt));
	}

	private static void writeInput(OutputStream stream, String input) {
		try (stream) {
			if (input != null && !input.isEmpty()) {
				stream.write(input.getBytes(StandardCharsets.UTF_8));
				stream.flush();
			}
		}
		catch (IOException ignored) {
			// The program exited or closed stdin before reading all of the input.
		}
	}

	private static void destroy(Process process) {
		process.descendants().forEach(ProcessHandle::destroyForcibly);
		process.destroyForcibly();
	}

	private static void join(Thread thread) {
		try {
			thread.join(2_000);
		}
		catch (InterruptedException error) {
			Thread.currentThread().interrupt();
		}
	}

	private static long elapsedMs(long startedAt) {
		return TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startedAt);
	}

	/**
	 * Drains a process stream into a bounded buffer.
	 *
	 * @since v1.1.0
	 * @author BrunoRNS
	 */
	private static final class OutputCollector implements Runnable {

		private final InputStream input;

		private final int limit;

		private final ByteArrayOutputStream buffer = new ByteArrayOutputStream();

		private volatile boolean truncated;

		OutputCollector(InputStream input, int limit) {
			this.input = input;
			this.limit = limit;
		}

		@Override
		public void run() {
			byte[] chunk = new byte[8_192];
			try (input) {
				int read;
				while ((read = input.read(chunk)) != -1) {
					int remaining = limit - buffer.size();
					if (remaining > 0) {
						buffer.write(chunk, 0, Math.min(read, remaining));
					}
					if (read > remaining) {
						truncated = true;
					}
				}
			}
			catch (IOException ignored) {
				// The stream was closed because the process was killed.
			}
		}

		String output() {
			String output = buffer.toString(StandardCharsets.UTF_8);
			return JVM_OPTION_NOTICE.matcher(output).replaceAll("");
		}

		boolean truncated() {
			return truncated;
		}

	}

}
