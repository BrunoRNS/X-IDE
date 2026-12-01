package org.xide.sandbox.nsjail;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import org.xide.config.SubmitConfig;

/**
 * Materialized nsjail profile used to wrap one execution.
 *
 * <p>
 * The profiles live in {@code src/main/resources/nsjail}. Each execution gets its own
 * generated copy with the workspace path, UID/GID mapping, timeout and memory limit
 * substituted, so concurrent workspaces cannot leak into each other. When nsjail is not
 * installed and the configuration does not require it, {@link #wrap(List)} returns the
 * original command so unit tests and local development can still run.
 *
 * @since v1.1.0
 * @author BrunoRNS
 */
public final class NSJailProfile implements AutoCloseable {

	/**
	 * Profile kind.
	 */
	public enum Mode {

		/** Network namespace with loopback only. */
		EXECUTE("execute.cfg"),

		/** Keeps the container network namespace for the loopback DAP port. */
		DEBUG("debug.cfg");

		private final String resource;

		Mode(String resource) {
			this.resource = resource;
		}

		String resource() {
			return resource;
		}

	}

	private static final String RESOURCE_ROOT = "/nsjail/";

	private final Path nsjailPath;

	private final Path configFile;

	private final boolean enabled;

	private NSJailProfile(Path nsjailPath, Path configFile, boolean enabled) {
		this.nsjailPath = nsjailPath;
		this.configFile = configFile;
		this.enabled = enabled;
	}

	/**
	 * Creates a profile for one execution.
	 * @param config worker configuration
	 * @param mode profile kind
	 * @param workspace per-execution workspace
	 * @param artifactRoot shared writable compiler artifact directory
	 * @param timeoutMs timeout in milliseconds
	 * @param memoryMb memory limit in megabytes
	 * @return the materialized profile
	 */
	public static NSJailProfile create(SubmitConfig config, Mode mode, Path workspace, Path artifactRoot,
			long timeoutMs, int memoryMb) {
		boolean available = Files.isExecutable(config.nsjailPath());
		if (!available && config.requireNsjail()) {
			throw new IllegalStateException("nsjail is required but not executable at " + config.nsjailPath());
		}
		if (!available) {
			return new NSJailProfile(config.nsjailPath(), null, false);
		}
		try {
			String template = readResource(mode);
			long seconds = Math.max(1, (timeoutMs + 999) / 1000);
			String rendered = template.replace("{{WORKSPACE}}", escape(workspace.toString()))
				.replace("{{ARTIFACT_ROOT}}", escape(artifactRoot.toString()))
				.replace("{{TIME_LIMIT_SECONDS}}", Long.toString(seconds))
				.replace("{{CPU_SECONDS}}", Long.toString(seconds))
				.replace("{{MEMORY_MB}}", Integer.toString(Math.max(16, memoryMb)))
				.replace("{{UID}}", Integer.toString(config.sandboxUid()))
				.replace("{{GID}}", Integer.toString(config.sandboxGid()))
				.replace("{{PATH}}", escape(System.getenv().getOrDefault("PATH", "/usr/local/bin:/usr/bin:/bin")));
			Path configFile = Files.createTempFile("xide-nsjail-", ".cfg");
			Files.writeString(configFile, rendered, StandardCharsets.UTF_8);
			return new NSJailProfile(config.nsjailPath(), configFile, true);
		}
		catch (IOException error) {
			throw new UncheckedIOException("Unable to materialize the nsjail profile", error);
		}
	}

	private static String readResource(Mode mode) throws IOException {
		try (InputStream input = NSJailProfile.class.getResourceAsStream(RESOURCE_ROOT + mode.resource())) {
			if (input == null) {
				throw new IOException("Missing nsjail profile resource: " + RESOURCE_ROOT + mode.resource());
			}
			return new String(input.readAllBytes(), StandardCharsets.UTF_8);
		}
	}

	private static String escape(String value) {
		return value.replace("\\", "\\\\").replace("\"", "\\\"");
	}

	/**
	 * Wraps a command with nsjail, or returns it unchanged when the sandbox is disabled.
	 * @param command original command
	 * @return the command to execute
	 */
	public List<String> wrap(List<String> command) {
		if (!enabled) {
			return List.copyOf(command);
		}
		List<String> wrapped = new ArrayList<>(command.size() + 6);
		wrapped.add(nsjailPath.toString());
		// nsjail logs to stderr, which is merged with the program output. Keep only
		// warnings and fatal diagnostics so the response contains just the program.
		wrapped.add("--quiet");
		wrapped.add("--config");
		wrapped.add(configFile.toString());
		wrapped.add("--");
		wrapped.addAll(command);
		return List.copyOf(wrapped);
	}

	/**
	 * Reports whether nsjail is active for this profile.
	 * @return {@code true} when commands are wrapped
	 */
	public boolean enabled() {
		return enabled;
	}

	/**
	 * Returns the generated profile path, or {@code null} when nsjail is disabled.
	 * @return the profile path
	 */
	public Path configFile() {
		return configFile;
	}

	/**
	 * Deletes the generated profile.
	 */
	@Override
	public void close() {
		if (configFile == null) {
			return;
		}
		try {
			Files.deleteIfExists(configFile);
		}
		catch (IOException ignored) {
			// A leftover profile in /tmp is harmless and is removed by the OS.
		}
	}

}
