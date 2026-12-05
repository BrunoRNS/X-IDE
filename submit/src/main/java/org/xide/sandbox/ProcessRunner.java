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
import java.util.logging.Level;
import java.util.logging.Logger;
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
 * <p>
 * The worker environment is never inherited because it contains the worker token and TLS
 * material. Every caller passes an explicit minimal environment.
 *
 * @since v1.1.0
 * @author BrunoRNS
 */
public final class ProcessRunner {

	private static final Logger LOGGER = Logger.getLogger(ProcessRunner.class.getName());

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
		ProcessBuilder builder = builder(command, workingDirectory, environment);
		Process process;
		try {
			process = builder.start();
		}
		catch (IOException error) {
			return startFailure(error, startedAt);
		}
		OutputCollector collector = new OutputCollector(process.getInputStream(), maxOutputBytes);
		Thread reader = startReader(collector);
		Thread writer = startWriter(process.getOutputStream(), input);
		boolean finished = waitFor(process, timeoutMs);
		join(reader);
		join(writer);
		int exitCode = exitCode(process);
		long elapsed = elapsedMs(startedAt);
		return new ProcessOutcome(collector.output(), exitCode, !finished, collector.truncated(), elapsed);
	}

	private static ProcessBuilder builder(List<String> command, Path workingDirectory,
			Map<String, String> environment) {
		ProcessBuilder builder = new ProcessBuilder(command);
		builder.directory(workingDirectory.toFile());
		builder.redirectErrorStream(true);
		builder.environment().clear();
		builder.environment().putAll(environment);
		return builder;
	}

	private static ProcessOutcome startFailure(IOException error, long startedAt) {
		long elapsed = elapsedMs(startedAt);
		return new ProcessOutcome("Unable to start the program: " + error.getMessage(), -1, false, false, elapsed);
	}

	private static Thread startReader(OutputCollector collector) {
		Thread reader = new Thread(collector, "xide-submit-output");
		reader.setDaemon(true);
		reader.start();
		return reader;
	}

	private static Thread startWriter(OutputStream stream, String input) {
		Thread writer = new Thread(() -> writeInput(stream, input), "xide-submit-input");
		writer.setDaemon(true);
		writer.start();
		return writer;
	}

	private static void writeInput(OutputStream stream, String input) {
		try (stream) {
			if (input != null && !input.isEmpty()) {
				stream.write(input.getBytes(StandardCharsets.UTF_8));
				stream.flush();
			}
		}
		catch (IOException ignored) {
			LOGGER.log(Level.FINER, "Failed to write input: {0}", ignored.getMessage());
		}
	}

	private static boolean waitFor(Process process, long timeoutMs) throws InterruptedException {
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
			waitAfterDestroy(process);
		}
		return finished;
	}

	private static void waitAfterDestroy(Process process) {
		try {
			process.waitFor(2, TimeUnit.SECONDS);
		}
		catch (InterruptedException error) {
			Thread.currentThread().interrupt();
		}
	}

	private static void destroy(Process process) {
		List<ProcessHandle> descendants = process.descendants().toList();
		for (ProcessHandle descendant : descendants) {
			descendant.destroyForcibly();
		}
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

	private static int exitCode(Process process) {
		try {
			return process.exitValue();
		}
		catch (IllegalThreadStateException ignored) {
			return -1;
		}
	}

	private static long elapsedMs(long startedAt) {
		long elapsed = System.nanoTime() - startedAt;
		return TimeUnit.NANOSECONDS.toMillis(elapsed);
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

		private OutputCollector(InputStream input, int limit) {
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
				LOGGER.log(Level.FINER, "Failed to read output: {0}", ignored.getMessage());
			}
		}

		private String output() {
			String output = buffer.toString(StandardCharsets.UTF_8);
			return JVM_OPTION_NOTICE.matcher(output).replaceAll("");
		}

		private boolean truncated() {
			return truncated;
		}

	}

}
