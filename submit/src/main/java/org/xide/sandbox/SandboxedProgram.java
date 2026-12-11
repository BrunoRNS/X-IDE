package org.xide.sandbox;

import java.io.File;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.xide.config.SubmitConfig;
import org.xide.language.Language;
import org.xide.sandbox.nsjail.NSJailProfile;

import io.simpleide.api.Languages;
import io.simpleide.language.AbstractLanguage;

/**
 * A source file prepared with the SIMPLE-IDE 1.1.0 language API and executed under
 * nsjail.
 *
 * <p>
 * The class writes the source into a private workspace, asks
 * {@link io.simpleide.api.Languages} to build the exact compiler or interpreter command
 * used by SIMPLE-IDE, runs the compilation steps once, and then runs the final command
 * once per input. Each process is wrapped by {@link NSJailProfile}, receives the complete
 * input followed by EOF, and returns its merged output. Temporary artifacts are removed
 * by the language's own cleanup hook when the program is closed.
 *
 * <p>
 * Every synchronous execution starts by cleaning the sandbox temporary directory, so a
 * program never observes files left behind by a previous student.
 *
 * @since v1.1.0
 * @author BrunoRNS
 */
public final class SandboxedProgram implements AutoCloseable {

	private static final Path USER_CPU_TIME_SCRIPT = Path.of("/opt/xide/worker-time.sh");

	private static final Field PROCESS_STEPS = field("processSteps");

	private static final Field PROCESS_BUILDER = field("pb");

	private static final Method EXECUTION_FINISHED = method("onExecutionFinished");

	private final SubmitConfig config;

	private final Language language;

	private final Path workspace;

	private final Path artifactRoot;

	private final AbstractLanguage delegate;

	private final List<List<String>> compileCommands;

	private final List<String> executeCommand;

	private final ProcessRunner runner;

	private final int memoryMb;

	private boolean closed;

	private SandboxedProgram(SubmitConfig config, Language language, Path workspace, Path artifactRoot,
			AbstractLanguage delegate, List<List<String>> compileCommands, List<String> executeCommand, int memoryMb) {
		this.config = config;
		this.language = language;
		this.workspace = workspace;
		this.artifactRoot = artifactRoot;
		this.delegate = delegate;
		this.compileCommands = List.copyOf(compileCommands);
		this.executeCommand = List.copyOf(executeCommand);
		this.runner = new ProcessRunner(config.maxOutputBytes());
		this.memoryMb = effectiveMemoryMb(language, memoryMb);
	}

	/**
	 * Creates a prepared program.
	 * @param config worker configuration
	 * @param language requested language
	 * @param fileName requested file name, may be {@code null}
	 * @param code source code
	 * @param memoryMb requested memory limit
	 * @return the prepared program
	 */
	public static SandboxedProgram create(SubmitConfig config, Language language, String fileName, String code,
			int memoryMb) {
		Path workspace = null;
		try {
			Path workspaceRoot = config.workspaceRoot();
			Path artifactRoot = workspaceRoot.resolve("tmp");
			Files.createDirectories(artifactRoot);
			SandboxPermissions.makeWritable(artifactRoot);
			workspace = Files.createDirectories(workspaceRoot.resolve("exec-" + UUID.randomUUID()));
			SandboxPermissions.prepareWorkspace(workspace);
			Path source = workspace.resolve(language.safeFileName(fileName));
			String content = code == null ? "" : code;
			Files.writeString(source, content, StandardCharsets.UTF_8);
			SandboxPermissions.makeReadable(source);
			AbstractLanguage delegate = Languages.create(source);
			SandboxPermissions.exposeLanguageArtifacts(delegate);
			List<List<String>> commands = commandsOf(delegate);
			if (commands.isEmpty()) {
				throw new IllegalStateException("The " + language.displayName() + " toolchain produced no command");
			}
			List<String> executeCommand = commands.get(commands.size() - 1);
			List<List<String>> compileCommands = commands.subList(0, commands.size() - 1);
			return new SandboxedProgram(config, language, workspace, artifactRoot, delegate, compileCommands,
					executeCommand, memoryMb);
		}
		catch (IOException error) {
			SandboxPermissions.deleteRecursively(workspace);
			throw new UncheckedIOException("Unable to prepare the execution workspace", error);
		}
		catch (RuntimeException error) {
			SandboxPermissions.deleteRecursively(workspace);
			throw error;
		}
	}

	/**
	 * Reads a reflective field from the SIMPLE-IDE language API.
	 * @param name field name
	 * @return the accessible field
	 */
	private static Field field(String name) {
		try {
			Field field = AbstractLanguage.class.getDeclaredField(name);
			field.setAccessible(true);
			return field;
		}
		catch (NoSuchFieldException error) {
			throw new ExceptionInInitializerError(error);
		}
	}

	/**
	 * Reads a reflective method from the SIMPLE-IDE language API.
	 * @param name method name
	 * @return the accessible method
	 */
	private static Method method(String name) {
		try {
			Method method = AbstractLanguage.class.getDeclaredMethod(name);
			method.setAccessible(true);
			return method;
		}
		catch (NoSuchMethodException error) {
			throw new ExceptionInInitializerError(error);
		}
	}

	/**
	 * Extracts the compiler and execution commands from a SIMPLE-IDE language.
	 * @param language language instance
	 * @return the commands, with the execution command last
	 */
	@SuppressWarnings("unchecked")
	private static List<List<String>> commandsOf(AbstractLanguage language) {
		try {
			List<ProcessBuilder> steps = (List<ProcessBuilder>) PROCESS_STEPS.get(language);
			if (steps != null && !steps.isEmpty()) {
				List<List<String>> commands = new ArrayList<>(steps.size());
				for (ProcessBuilder step : steps) {
					commands.add(List.copyOf(step.command()));
				}
				return commands;
			}
			ProcessBuilder builder = (ProcessBuilder) PROCESS_BUILDER.get(language);
			if (builder != null) {
				return List.of(List.copyOf(builder.command()));
			}
			return List.of();
		}
		catch (IllegalAccessException error) {
			throw new IllegalStateException("Unable to read the SIMPLE-IDE language command", error);
		}
	}

	/**
	 * Applies the language memory floor to a client supplied limit.
	 * @param language requested language
	 * @param requested requested memory in megabytes
	 * @return the effective memory limit
	 */
	private static int effectiveMemoryMb(Language language, int requested) {
		int floor = switch (language) {
			case KOTLIN -> 2_560;
			case JAVA, GROOVY, GO, JAVASCRIPT -> 1_024;
			case CSHARP, CPP, C, RUST -> 512;
			case PYTHON -> 128;
		};
		return Math.max(Math.max(16, requested), floor);
	}

	/**
	 * Builds the minimal environment used by one sandboxed process.
	 * @param workspace per-execution workspace
	 * @param memoryMb memory limit in megabytes
	 * @return the environment variables
	 */
	private static Map<String, String> environment(Path workspace, int memoryMb) {
		Map<String, String> environment = new HashMap<>();
		environment.put("HOME", workspace.resolve("home").toString());
		environment.put("TMPDIR", workspace.resolve("tmp").toString());
		environment.put("LANG", "C.UTF-8");
		environment.put("LC_ALL", "C.UTF-8");
		environment.put("PYTHONUNBUFFERED", "1");
		environment.put("PYTHONIOENCODING", "utf-8");
		environment.put("GOCACHE", workspace.resolve("cache").resolve("go-build").toString());
		environment.put("GOPATH", workspace.resolve("go").toString());
		environment.put("GOMODCACHE", workspace.resolve("go").resolve("pkg").resolve("mod").toString());
		environment.put("JAVA_TOOL_OPTIONS",
				"-Xmx" + Math.min(512, Math.max(128, memoryMb / 2 - 256))
						+ "m -XX:CompressedClassSpaceSize=64m -XX:MaxMetaspaceSize=128m"
						+ " -XX:ReservedCodeCacheSize=32m -Xss256k -XX:ActiveProcessorCount=1"
						+ " -XX:+UseSerialGC -XX:TieredStopAtLevel=1");
		String path = System.getenv("PATH");
		if (path == null || path.isBlank()) {
			path = "/usr/local/bin:/usr/bin:/bin";
		}
		environment.put("PATH", path);
		copyToolchainRoot(environment, "RUSTUP_HOME", ".rustup");
		copyToolchainRoot(environment, "CARGO_HOME", ".cargo");
		return Map.copyOf(environment);
	}

	/**
	 * Carries a toolchain root from the worker environment into the sandbox.
	 * @param environment sandbox environment
	 * @param name environment variable name
	 * @param fallbackDirectory directory below the worker home
	 */
	private static void copyToolchainRoot(Map<String, String> environment, String name, String fallbackDirectory) {
		String value = System.getenv(name);
		if (value == null || value.isBlank()) {
			String home = System.getProperty("user.home");
			if (home == null) {
				return;
			}
			Path fallback = Path.of(home, fallbackDirectory);
			value = fallback.toString();
		}
		Path directory = Path.of(value);
		if (Files.isDirectory(directory)) {
			environment.put(name, value);
		}
	}

	/**
	 * Runs the compilation steps, if the language has any.
	 * @param timeoutMs timeout for each compilation step
	 * @return the last compilation outcome, or a successful empty outcome
	 * @throws InterruptedException when the caller is interrupted
	 */
	public ProcessOutcome compile(long timeoutMs) throws InterruptedException {
		if (compileCommands.isEmpty()) {
			return new ProcessOutcome("", 0, false, false, 0);
		}
		for (List<String> command : compileCommands) {
			ProcessOutcome outcome = run(command, "", timeoutMs, memoryMb, false);
			if (!outcome.succeeded()) {
				return outcome;
			}
		}
		return new ProcessOutcome("", 0, false, false, 0);
	}

	/**
	 * Runs the program once with the complete input.
	 * @param input standard input, delivered all at once and followed by EOF
	 * @param timeoutMs timeout in milliseconds
	 * @return the captured outcome
	 * @throws InterruptedException when the caller is interrupted
	 */
	public ProcessOutcome execute(String input, long timeoutMs) throws InterruptedException {
		return execute(input, timeoutMs, memoryMb);
	}

	/**
	 * Runs the program once with the complete input and a specific memory limit.
	 * @param input standard input, delivered all at once and followed by EOF
	 * @param timeoutMs timeout in milliseconds
	 * @param memoryMb memory limit in megabytes for this execution
	 * @return the captured outcome
	 * @throws InterruptedException when the caller is interrupted
	 */
	public ProcessOutcome execute(String input, long timeoutMs, int memoryMb) throws InterruptedException {
		return run(executeCommand, input, timeoutMs, effectiveMemoryMb(language, memoryMb), false);
	}

	/**
	 * Runs the program and measures user CPU time in the worker container.
	 * @param input standard input, delivered all at once and followed by EOF
	 * @param timeoutMs timeout in milliseconds
	 * @param memoryMb memory limit in megabytes
	 * @return the captured outcome
	 * @throws InterruptedException when the caller is interrupted
	 */
	public ProcessOutcome executeWithUserCpuTime(String input, long timeoutMs, int memoryMb)
			throws InterruptedException {
		return run(executeCommand, input, timeoutMs, effectiveMemoryMb(language, memoryMb), true);
	}

	/**
	 * Cleans the sandbox temporary directory and runs one command under nsjail.
	 * @param command command to run
	 * @param input standard input
	 * @param timeoutMs timeout in milliseconds
	 * @param executionMemoryMb memory limit in megabytes
	 * @return the captured outcome
	 * @throws InterruptedException when the caller is interrupted
	 */
	private ProcessOutcome run(List<String> command, String input, long timeoutMs, int executionMemoryMb,
			boolean measureUserCpuTime) throws InterruptedException {
		List<String> resolved = resolveExecutable(command);
		CleanTmpUtil.clean(config, workspace);
		Path userCpuTimeFile = null;
		try (NSJailProfile profile = NSJailProfile.create(config, NSJailProfile.Mode.EXECUTE, workspace, artifactRoot,
				timeoutMs, executionMemoryMb)) {
			List<String> wrapped = profile.wrap(resolved);
			if (measureUserCpuTime && Files.isExecutable(USER_CPU_TIME_SCRIPT)) {
				userCpuTimeFile = createUserCpuTimeFile();
				wrapped = timeCommand(wrapped, userCpuTimeFile);
			}
			Map<String, String> environment = environment(workspace, executionMemoryMb);
			ProcessOutcome outcome = runner.run(wrapped, workspace, input, timeoutMs, environment);
			if (userCpuTimeFile == null || outcome.timedOut()) {
				return outcome;
			}
			return withUserCpuTime(outcome, userCpuTimeFile);
		}
		catch (IOException error) {
			throw new UncheckedIOException("Unable to measure user CPU time", error);
		}
		finally {
			deleteUserCpuTimeFileIfPresent(userCpuTimeFile);
		}
	}

	private Path createUserCpuTimeFile() throws IOException {
		return Files.createTempFile(Path.of("/run"), "xide-user-cpu-", ".txt",
				PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rw-------")));
	}

	private List<String> timeCommand(List<String> command, Path outputFile) {
		List<String> timed = new ArrayList<>(command.size() + 3);
		timed.add(USER_CPU_TIME_SCRIPT.toString());
		timed.add(outputFile.toString());
		timed.add("--");
		timed.addAll(command);
		return List.copyOf(timed);
	}

	private ProcessOutcome withUserCpuTime(ProcessOutcome outcome, Path outputFile) throws IOException {
		String measurement = Files.readString(outputFile, StandardCharsets.UTF_8).trim();
		double seconds;
		try {
			seconds = Double.parseDouble(measurement);
		}
		catch (NumberFormatException error) {
			throw new IOException("Invalid user CPU time reported by " + USER_CPU_TIME_SCRIPT, error);
		}
		if (!Double.isFinite(seconds) || seconds < 0) {
			throw new IOException("Invalid user CPU time reported by " + USER_CPU_TIME_SCRIPT);
		}
		long cpuMillis = Math.round(seconds * 1_000);
		return new ProcessOutcome(outcome.output(), outcome.exitCode(), outcome.timedOut(), outcome.truncated(),
				cpuMillis);
	}

	private void deleteUserCpuTimeFileIfPresent(Path file) {
		if (file == null) {
			return;
		}
		try {
			Files.deleteIfExists(file);
		}
		catch (IOException error) {
			throw new UncheckedIOException("Unable to clean up user CPU time measurement", error);
		}
	}

	/**
	 * Resolves the executable to an absolute path. nsjail calls {@code execve} directly
	 * and therefore does not search {@code PATH} like a shell would.
	 * @param command original command
	 * @return the command with an absolute executable path when it can be resolved
	 */
	private static List<String> resolveExecutable(List<String> command) {
		if (command.isEmpty()) {
			return command;
		}
		String executable = command.get(0);
		if (executable.contains("/")) {
			return command;
		}
		String path = System.getenv("PATH");
		if (path == null || path.isBlank()) {
			path = "/usr/local/bin:/usr/bin:/bin";
		}
		String[] directories = path.split(File.pathSeparator);
		for (String directory : directories) {
			if (directory.isBlank()) {
				continue;
			}
			Path candidate = Path.of(directory, executable);
			if (Files.isRegularFile(candidate) && Files.isExecutable(candidate)) {
				List<String> resolved = new ArrayList<>(command);
				resolved.set(0, candidate.toString());
				return List.copyOf(resolved);
			}
		}
		return command;
	}

	/**
	 * Returns the language of this program.
	 * @return the language
	 */
	public Language language() {
		return language;
	}

	/**
	 * Returns the private workspace of this program.
	 * @return the workspace
	 */
	public Path workspace() {
		return workspace;
	}

	/**
	 * Cleans compiler artifacts and removes the workspace.
	 */
	@Override
	public void close() {
		if (closed) {
			return;
		}
		closed = true;
		try {
			EXECUTION_FINISHED.invoke(delegate);
		}
		catch (IllegalAccessException | InvocationTargetException ignored) {
		}
		SandboxPermissions.deleteRecursively(workspace);
	}

}
