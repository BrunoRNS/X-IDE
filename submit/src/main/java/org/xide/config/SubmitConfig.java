package org.xide.config;

import java.net.URI;
import java.nio.file.Path;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Set;

import org.xide.language.LanguageTimeouts;

/**
 * Runtime configuration of the isolated worker, read from the container environment.
 *
 * <p>
 * The worker connects outbound to the main server only. Every value has a safe default so
 * a developer can start the worker locally with {@code java -jar submit-all.jar}; the
 * Docker image overrides the paths and the server URL. {@code SUBMIT_ROLES} selects which
 * feature controllers are registered.
 *
 * @since v1.1.0
 * @author BrunoRNS
 */
public final class SubmitConfig {

	private static final String DEFAULT_SERVER_URL = "wss://full-server:8443/ws/submit";

	private final String serverUrl;

	private final String tlsFingerprint;

	private final String serverIp;

	private final String workerToken;

	private final Path tlsCertificate;

	private final Path workspaceRoot;

	private final Path nsjailPath;

	private final boolean requireNsjail;

	private final int sandboxUid;

	private final int sandboxGid;

	private final long defaultTimeoutMs;

	private final long maxTimeoutMs;

	private final long compileTimeoutMs;

	private final int maxOutputBytes;

	private final int memoryMb;

	private final int queueCapacity;

	private final boolean debugEnabled;

	private final long debugTimeoutMs;

	private final long reconnectDelayMs;

	private final boolean validateToolchains;

	private final Set<String> roles;

	private SubmitConfig(String serverUrl, String tlsFingerprint, String serverIp, String workerToken,
			Path tlsCertificate, Path workspaceRoot, Path nsjailPath, boolean requireNsjail, int sandboxUid,
			int sandboxGid, long defaultTimeoutMs, long maxTimeoutMs, long compileTimeoutMs, int maxOutputBytes,
			int memoryMb, int queueCapacity, boolean debugEnabled, long debugTimeoutMs, long reconnectDelayMs,
			boolean validateToolchains, Set<String> roles) {
		this.serverUrl = serverUrl;
		this.tlsFingerprint = tlsFingerprint;
		this.serverIp = serverIp;
		this.workerToken = workerToken;
		this.tlsCertificate = tlsCertificate;
		this.workspaceRoot = workspaceRoot;
		this.nsjailPath = nsjailPath;
		this.requireNsjail = requireNsjail;
		this.sandboxUid = sandboxUid;
		this.sandboxGid = sandboxGid;
		this.defaultTimeoutMs = defaultTimeoutMs;
		this.maxTimeoutMs = maxTimeoutMs;
		this.compileTimeoutMs = compileTimeoutMs;
		this.maxOutputBytes = maxOutputBytes;
		this.memoryMb = memoryMb;
		this.queueCapacity = queueCapacity;
		this.debugEnabled = debugEnabled;
		this.debugTimeoutMs = debugTimeoutMs;
		this.reconnectDelayMs = reconnectDelayMs;
		this.validateToolchains = validateToolchains;
		this.roles = Set.copyOf(roles);
	}

	/**
	 * Reads the configuration from the process environment.
	 * @return the resolved configuration
	 */
	public static SubmitConfig fromEnvironment() {
		String serverUrl = env("SUBMIT_SERVER_URL", DEFAULT_SERVER_URL);
		String serverIp = env("SUBMIT_SERVER_IP", null);
		if (serverIp == null) {
			serverIp = hostOf(serverUrl);
		}
		return new SubmitConfig(serverUrl, env("SUBMIT_TLS_FINGERPRINT", null), serverIp,
				env("SUBMIT_WORKER_TOKEN", null), pathEnv("SUBMIT_TLS_CERT", "/etc/nginx/certs/server.crt"),
				pathEnv("SUBMIT_WORKSPACE", "/var/lib/xide/submit"), pathEnv("SUBMIT_NSJAIL_PATH", "/usr/sbin/nsjail"),
				booleanEnv("SUBMIT_REQUIRE_NSJAIL", true), intEnv("SUBMIT_SANDBOX_UID", 65534),
				intEnv("SUBMIT_SANDBOX_GID", 65534),
				longEnv("SUBMIT_DEFAULT_TIMEOUT_MS", LanguageTimeouts.DEFAULT_BASE_TIMEOUT_MS),
				longEnv("SUBMIT_MAX_TIMEOUT_MS", LanguageTimeouts.DEFAULT_MAX_TIMEOUT_MS),
				longEnv("SUBMIT_COMPILE_TIMEOUT_MS", 30_000), intEnv("SUBMIT_MAX_OUTPUT_BYTES", 1_048_576),
				intEnv("SUBMIT_MEMORY_MB", 256), intEnv("SUBMIT_QUEUE_CAPACITY", 64),
				booleanEnv("SUBMIT_DEBUG_ENABLED", true), longEnv("SUBMIT_DEBUG_TIMEOUT_MS", 120_000),
				longEnv("SUBMIT_RECONNECT_DELAY_MS", 5_000), booleanEnv("SUBMIT_VALIDATE_TOOLCHAINS", true),
				rolesEnv("SUBMIT_ROLES", "all"));
	}

	private static String hostOf(String url) {
		try {
			URI uri = URI.create(url);
			String host = uri.getHost();
			return host == null || host.isBlank() ? null : host;
		}
		catch (IllegalArgumentException error) {
			return null;
		}
	}

	/**
	 * Reads a filesystem path from the environment.
	 * @param name variable name
	 * @param fallback default value
	 * @return the absolute normalized path
	 */
	private static Path pathEnv(String name, String fallback) {
		String value = env(name, fallback);
		Path path = Path.of(value);
		Path absolute = path.toAbsolutePath();
		return absolute.normalize();
	}

	private static String env(String name, String fallback) {
		String value = System.getenv(name);
		return value == null || value.isBlank() ? fallback : value.trim();
	}

	private static long longEnv(String name, long fallback) {
		String value = env(name, null);
		return value == null ? fallback : Long.parseLong(value);
	}

	private static int intEnv(String name, int fallback) {
		String value = env(name, null);
		return value == null ? fallback : Integer.parseInt(value);
	}

	private static boolean booleanEnv(String name, boolean fallback) {
		String value = env(name, null);
		if (value == null) {
			return fallback;
		}
		return switch (value.toLowerCase(Locale.ROOT)) {
			case "1", "true", "yes", "on" -> true;
			case "0", "false", "no", "off" -> false;
			default -> throw new IllegalArgumentException(name + " must be a boolean (true/false)");
		};
	}

	private static Set<String> rolesEnv(String name, String fallback) {
		String value = env(name, fallback);
		Set<String> roles = new LinkedHashSet<>();
		for (String role : value.split(",")) {
			String normalized = role.trim().toLowerCase(Locale.ROOT);
			if (!normalized.isEmpty()) {
				roles.add(normalized);
			}
		}
		roles.remove("core");
		if (roles.isEmpty() || roles.contains("all")) {
			return Set.of("all");
		}
		return Set.copyOf(roles);
	}

	/**
	 * Main server WebSocket endpoint the worker connects to.
	 * @return the endpoint URL
	 */
	public String serverUrl() {
		return serverUrl;
	}

	/**
	 * Optional pinned SHA-256 certificate fingerprint for the main server.
	 * @return the configured fingerprint, or {@code null}
	 */
	public String tlsFingerprint() {
		return tlsFingerprint;
	}

	/**
	 * Single main-server address this worker is allowed to reach. It is captured once at
	 * startup, so changing the allowed address requires restarting the worker JAR.
	 * @return the pinned server host or IP, or {@code null} when it cannot be derived
	 */
	public String serverIp() {
		return serverIp;
	}

	/**
	 * Optional shared secret sent in the worker handshake.
	 * @return the worker token, or {@code null}
	 */
	public String workerToken() {
		return workerToken;
	}

	/**
	 * Certificate file used to derive the pinned fingerprint when
	 * {@link #tlsFingerprint()} is absent.
	 * @return the certificate path
	 */
	public Path tlsCertificate() {
		return tlsCertificate;
	}

	/**
	 * Directory where per-execution workspaces are created.
	 * @return the workspace root
	 */
	public Path workspaceRoot() {
		return workspaceRoot;
	}

	/**
	 * Path of the {@code nsjail} executable.
	 * @return the nsjail path
	 */
	public Path nsjailPath() {
		return nsjailPath;
	}

	/**
	 * Whether execution must fail when nsjail is unavailable.
	 * @return {@code true} when the sandbox is mandatory
	 */
	public boolean requireNsjail() {
		return requireNsjail;
	}

	/**
	 * Outside UID mapped to root inside the sandbox.
	 * @return the sandbox UID
	 */
	public int sandboxUid() {
		return sandboxUid;
	}

	/**
	 * Outside GID mapped to root inside the sandbox.
	 * @return the sandbox GID
	 */
	public int sandboxGid() {
		return sandboxGid;
	}

	/**
	 * Base execution timeout in milliseconds, scaled by the resolved language when a
	 * {@code /test} or {@code /submit} request does not provide a timeout.
	 * @return the base timeout
	 */
	public long defaultTimeoutMs() {
		return defaultTimeoutMs;
	}

	/**
	 * Upper bound accepted for a client supplied timeout.
	 * @return the maximum timeout in milliseconds
	 */
	public long maxTimeoutMs() {
		return maxTimeoutMs;
	}

	/**
	 * Timeout of one compilation step in milliseconds.
	 * @return the compile timeout
	 */
	public long compileTimeoutMs() {
		return compileTimeoutMs;
	}

	/**
	 * Maximum number of output bytes retained for one execution.
	 * @return the output cap
	 */
	public int maxOutputBytes() {
		return maxOutputBytes;
	}

	/**
	 * Memory limit applied by the sandbox, in megabytes.
	 * @return the memory limit
	 */
	public int memoryMb() {
		return memoryMb;
	}

	/**
	 * Maximum number of queued executions before callers block.
	 * @return the queue capacity
	 */
	public int queueCapacity() {
		return queueCapacity;
	}

	/**
	 * Whether the debug controller is enabled.
	 * @return {@code true} when debug sessions are accepted
	 */
	public boolean debugEnabled() {
		return debugEnabled;
	}

	/**
	 * Maximum duration of a debug session in milliseconds.
	 * @return the debug timeout
	 */
	public long debugTimeoutMs() {
		return debugTimeoutMs;
	}

	/**
	 * Delay before reconnecting to the main server after a disconnect.
	 * @return the reconnect delay in milliseconds
	 */
	public long reconnectDelayMs() {
		return reconnectDelayMs;
	}

	/**
	 * Whether every SIMPLE-IDE toolchain must be present at startup.
	 * @return {@code true} when missing toolchains abort startup
	 */
	public boolean validateToolchains() {
		return validateToolchains;
	}

	/**
	 * Execution roles enabled for this worker, or {@code all}.
	 * @return the enabled roles
	 */
	public Set<String> roles() {
		return roles;
	}

	/**
	 * Reports whether a feature role is enabled.
	 * @param role feature role, such as {@code test}, {@code debug} or {@code submit}
	 * @return {@code true} when the feature must be registered
	 */
	public boolean roleEnabled(String role) {
		return roles.contains("all") || (role != null && roles.contains(role.toLowerCase(Locale.ROOT)));
	}

}
