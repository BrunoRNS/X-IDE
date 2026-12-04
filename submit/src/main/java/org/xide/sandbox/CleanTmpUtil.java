package org.xide.sandbox;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import org.xide.config.SubmitConfig;

/**
 * Cleans the sandbox temporary directory before a synchronous execution starts.
 *
 * <p>
 * The actual deletion is delegated to {@code clean_tmp.sh}, which removes only entries
 * owned by the sandbox user. Java never asks for root privileges or runs {@code sudo};
 * the worker invokes the script directly, and the script performs the filesystem work
 * with the permissions of the worker user. Entries the worker cannot remove are left
 * untouched instead of failing the submission.
 *
 * @since v1.1.0
 * @author BrunoRNS
 */
public final class CleanTmpUtil {

	private static final String SCRIPT_RESOURCE = "/sandbox/clean_tmp.sh";

	private static final String SHELL = "/bin/sh";

	private static final String TEMP_ROOT = "/tmp";

	private static final long TIMEOUT_MS = 10_000;

	private static final int MAX_OUTPUT_BYTES = 65_536;

	private CleanTmpUtil() {
	}

	/**
	 * Cleans the sandbox temporary directory.
	 * @param config worker configuration
	 * @param workspace per-execution workspace used as the script working directory
	 * @throws InterruptedException when the worker is interrupted
	 */
	public static void clean(SubmitConfig config, Path workspace) throws InterruptedException {
		if (!config.requireNsjail()) {
			return;
		}
		clean(Path.of(TEMP_ROOT), config.sandboxUid(), workspace);
	}

	/**
	 * Cleans a temporary directory owned by the sandbox user.
	 * @param root directory to clean
	 * @param sandboxUid user that owns the sandbox files
	 * @param workspace directory used as the script working directory
	 * @throws InterruptedException when the worker is interrupted
	 */
	static void clean(Path root, int sandboxUid, Path workspace) throws InterruptedException {
		Path shell = Path.of(SHELL);
		if (!Files.isExecutable(shell)) {
			throw new IllegalStateException("The sandbox cleanup shell is not executable: " + SHELL);
		}
		String script = readScript();
		ProcessRunner runner = new ProcessRunner(MAX_OUTPUT_BYTES);
		Map<String, String> environment = scriptEnvironment(root, sandboxUid);
		List<String> command = List.of(SHELL, "-s");
		ProcessOutcome outcome = runner.run(command, workspace, script, TIMEOUT_MS, environment);
		if (outcome.timedOut() || outcome.exitCode() != 0) {
			throw new IllegalStateException("Unable to clean the sandbox temporary directory before execution");
		}
	}

	/**
	 * Builds the minimal environment used by the cleanup script.
	 * @param root directory to clean
	 * @param sandboxUid user that owns the sandbox files
	 * @return the script environment
	 */
	private static Map<String, String> scriptEnvironment(Path root, int sandboxUid) {
		String uid = Integer.toString(sandboxUid);
		return Map.of("PATH", "/usr/local/bin:/usr/bin:/bin", "LC_ALL", "C", "XIDE_CLEAN_TMP_ROOT", root.toString(),
				"XIDE_SANDBOX_UID", uid);
	}

	/**
	 * Reads the cleanup script from the worker JAR.
	 * @return the script text
	 */
	private static String readScript() {
		try (InputStream input = CleanTmpUtil.class.getResourceAsStream(SCRIPT_RESOURCE)) {
			if (input == null) {
				throw new IllegalStateException("Missing cleanup script resource: " + SCRIPT_RESOURCE);
			}
			return new String(input.readAllBytes(), StandardCharsets.UTF_8);
		}
		catch (IOException error) {
			throw new IllegalStateException("Unable to read the cleanup script", error);
		}
	}

}
