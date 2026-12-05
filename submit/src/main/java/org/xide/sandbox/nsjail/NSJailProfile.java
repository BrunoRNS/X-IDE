package org.xide.sandbox.nsjail;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.logging.Level;
import java.util.logging.Logger;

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

	private static final Logger LOGGER = Logger.getLogger(NSJailProfile.class.getName());

	/**
	 * Profile kind.
	 */
	public enum Mode {

		/** Network namespace with loopback only. */
		EXECUTE("execute.cfg"),

		/** Keeps the container network namespace for the loopback DAP port. */
		DEBUG("debug.cfg");

		private final String resource;

		private Mode(String resource) {
			this.resource = resource;
		}

		private String resource() {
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
			Path directory = artifactRoot == null ? workspace : artifactRoot;
			String template = readResource(mode);
			Map<String, String> values = profileValues(config, workspace, directory, timeoutMs, memoryMb);
			String rendered = render(template, values);
			Path configFile = Files.createTempFile(directory, "xide-nsjail-", ".cfg");
			Files.writeString(configFile, rendered, StandardCharsets.UTF_8);
			return new NSJailProfile(config.nsjailPath(), configFile, true);
		}
		catch (IOException error) {
			throw new UncheckedIOException("Unable to materialize the nsjail profile", error);
		}
	}

	/**
	 * Builds the placeholder values used by a profile template.
	 * @param config worker configuration
	 * @param workspace per-execution workspace
	 * @param artifactRoot shared compiler artifact directory
	 * @param timeoutMs timeout in milliseconds
	 * @param memoryMb memory limit in megabytes
	 * @return placeholder values keyed by placeholder name
	 */
	private static Map<String, String> profileValues(SubmitConfig config, Path workspace, Path artifactRoot,
			long timeoutMs, int memoryMb) {
		long seconds = Math.max(1, (timeoutMs + 999) / 1000);
		String javaHome = System.getenv("JAVA_HOME");
		if (javaHome == null || javaHome.isBlank()) {
			javaHome = System.getProperty("java.home", "");
		}
		String path = System.getenv("PATH");
		if (path == null || path.isBlank()) {
			path = "/usr/local/bin:/usr/bin:/bin";
		}
		Map<String, String> values = new LinkedHashMap<>();
		values.put("{{WORKSPACE}}", workspace.toString());
		values.put("{{ARTIFACT_ROOT}}", artifactRoot.toString());
		values.put("{{TIME_LIMIT_SECONDS}}", Long.toString(seconds));
		values.put("{{CPU_SECONDS}}", Long.toString(seconds));
		values.put("{{MEMORY_MB}}", Integer.toString(Math.max(16, memoryMb)));
		values.put("{{UID}}", Integer.toString(config.sandboxUid()));
		values.put("{{GID}}", Integer.toString(config.sandboxGid()));
		values.put("{{PATH}}", path);
		values.put("{{JAVA_HOME}}", javaHome);
		values.put("{{JAVA_TOOL_OPTIONS}}",
				"-Xmx" + Math.min(512, Math.max(128, memoryMb / 2 - 256))
						+ "m -XX:CompressedClassSpaceSize=64m -XX:MaxMetaspaceSize=128m"
						+ " -XX:ReservedCodeCacheSize=32m -Xss256k -XX:ActiveProcessorCount=1"
						+ " -XX:+UseSerialGC -XX:TieredStopAtLevel=1");
		return values;
	}

	/**
	 * Replaces every placeholder in a profile template.
	 * @param template profile template
	 * @param values placeholder values
	 * @return the rendered profile
	 */
	private static String render(String template, Map<String, String> values) {
		String rendered = template;
		for (Map.Entry<String, String> entry : values.entrySet()) {
			String value = escape(entry.getValue());
			rendered = rendered.replace(entry.getKey(), value);
		}
		return rendered;
	}

	/**
	 * Reads one profile template from the classpath.
	 * @param mode profile kind
	 * @return the template text
	 * @throws IOException when the resource is missing or unreadable
	 */
	private static String readResource(Mode mode) throws IOException {
		String resource = RESOURCE_ROOT + mode.resource();
		try (InputStream input = NSJailProfile.class.getResourceAsStream(resource)) {
			if (input == null) {
				throw new IOException("Missing nsjail profile resource: " + resource);
			}
			return new String(input.readAllBytes(), StandardCharsets.UTF_8);
		}
	}

	/**
	 * Escapes a value for a quoted nsjail string.
	 * @param value raw value
	 * @return the escaped value
	 */
	private static String escape(String value) {
		String escaped = value.replace("\\", "\\\\");
		return escaped.replace("\"", "\\\"");
	}

	/**
	 * Wraps a command with nsjail, or returns it unchanged when the sandbox is disabled.
	 * The quiet flag keeps nsjail diagnostics out of the merged program output.
	 * @param command original command
	 * @return the command to execute
	 */
	public List<String> wrap(List<String> command) {
		if (!enabled) {
			return List.copyOf(command);
		}
		List<String> wrapped = new ArrayList<>(command.size() + 6);
		wrapped.add(nsjailPath.toString());
		wrapped.add("--quiet");
		wrapped.add("--config");
		wrapped.add(configFile.toString());
		wrapped.add("--");
		wrapped.addAll(command);
		return List.copyOf(wrapped);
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
			LOGGER.log(Level.FINER, "Failed to delete config file: {0}", ignored.getMessage());
		}
	}

}
