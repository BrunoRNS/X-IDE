package org.xide.sandbox;

import java.io.IOException;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermission;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.stream.Stream;

import io.simpleide.language.AbstractLanguage;
import io.simpleide.language.compiler.AbstractCompilerLanguage;
import io.simpleide.language.jvmbytecode.AbstractBytecodeLanguage;

/**
 * Filesystem helpers that let the unprivileged nsjail user read and write the files an
 * execution needs.
 *
 * <p>
 * The worker runs as root so it can create user namespaces, but every sandboxed process
 * runs as {@code nobody}. Workspaces, compiler artifacts and the embedded SIMPLE-IDE
 * compiler JAR are therefore made accessible explicitly. Failures are ignored because a
 * non-POSIX filesystem (such as a developer machine on Windows) has no permission model.
 *
 * @since v1.1.0
 * @author BrunoRNS
 */
public final class SandboxPermissions {

	private final static Logger LOGGER = Logger.getLogger(SandboxPermissions.class.getName());

	private static final Set<PosixFilePermission> DIRECTORY_PERMISSIONS = EnumSet.of(PosixFilePermission.OWNER_READ,
			PosixFilePermission.OWNER_WRITE, PosixFilePermission.OWNER_EXECUTE, PosixFilePermission.GROUP_READ,
			PosixFilePermission.GROUP_WRITE, PosixFilePermission.GROUP_EXECUTE, PosixFilePermission.OTHERS_READ,
			PosixFilePermission.OTHERS_WRITE, PosixFilePermission.OTHERS_EXECUTE);

	private static final Set<PosixFilePermission> FILE_PERMISSIONS = EnumSet.of(PosixFilePermission.OWNER_READ,
			PosixFilePermission.OWNER_WRITE, PosixFilePermission.GROUP_READ, PosixFilePermission.GROUP_WRITE,
			PosixFilePermission.OTHERS_READ, PosixFilePermission.OTHERS_WRITE);

	private static final Set<PosixFilePermission> READ_ONLY_PERMISSIONS = EnumSet.of(PosixFilePermission.OWNER_READ,
			PosixFilePermission.GROUP_READ, PosixFilePermission.OTHERS_READ);

	private SandboxPermissions() {
	}

	/**
	 * Creates the standard writable directories inside a workspace.
	 * @param workspace workspace root
	 * @throws IOException when a directory cannot be created
	 */
	public static void prepareWorkspace(Path workspace) throws IOException {
		Files.createDirectories(workspace.resolve("home"));
		Files.createDirectories(workspace.resolve("tmp"));
		Files.createDirectories(workspace.resolve("cache"));
		makeWritable(workspace);
	}

	/**
	 * Makes a directory tree writable by the sandbox user.
	 * @param root directory or file to update
	 */
	public static void makeWritable(Path root) {
		if (root == null || !Files.exists(root)) {
			return;
		}
		try (Stream<Path> paths = Files.walk(root)) {
			List<Path> entries = paths.toList();
			for (Path path : entries) {
				boolean directory = Files.isDirectory(path);
				Set<PosixFilePermission> permissions = directory ? DIRECTORY_PERMISSIONS : FILE_PERMISSIONS;
				setPermissions(path, permissions);
			}
		}
		catch (IOException ignored) {
			LOGGER.log(Level.FINER, "Failed to make writable: {0}", ignored.getMessage());
		}
	}

	/**
	 * Makes a file readable by the sandbox user.
	 * @param file file to update
	 */
	public static void makeReadable(Path file) {
		if (file != null && Files.exists(file)) {
			setPermissions(file, READ_ONLY_PERMISSIONS);
		}
	}

	/**
	 * Applies POSIX permissions when the filesystem supports them.
	 * @param path file or directory
	 * @param permissions permissions to apply
	 */
	private static void setPermissions(Path path, Set<PosixFilePermission> permissions) {
		try {
			Files.setPosixFilePermissions(path, permissions);
		}
		catch (UnsupportedOperationException | IOException ignored) {
			LOGGER.log(Level.FINER, "Failed to set permissions for {0}: {1}",
					new Object[] { path, ignored.getMessage() });
		}
	}

	/**
	 * Gives the sandbox user access to the compiler artifacts and the embedded compiler.
	 * @param language language instance created by SIMPLE-IDE
	 */
	public static void exposeLanguageArtifacts(AbstractLanguage language) {
		if (language instanceof AbstractCompilerLanguage compiler) {
			Path directory = artifactDirectory(compiler);
			makeWritable(directory);
		}
		if (language instanceof AbstractBytecodeLanguage) {
			makeReadable(compilerJar());
		}
	}

	/**
	 * Reads the artifact directory from the SIMPLE-IDE compiler language.
	 * @param language compiler language
	 * @return the directory, or {@code null} when it is unavailable
	 */
	private static Path artifactDirectory(AbstractCompilerLanguage language) {
		try {
			Method method = AbstractCompilerLanguage.class.getDeclaredMethod("getArtifactDirectory");
			method.setAccessible(true);
			return (Path) method.invoke(language);
		}
		catch (NoSuchMethodException | IllegalAccessException | InvocationTargetException | RuntimeException ignored) {
			return null;
		}
	}

	/**
	 * Reads the embedded SIMPLE-IDE compiler JAR path.
	 * @return the JAR path, or {@code null} when it is unavailable
	 */
	private static Path compilerJar() {
		try {
			Field field = AbstractBytecodeLanguage.class.getDeclaredField("COMPILER_JAR");
			field.setAccessible(true);
			return (Path) field.get(null);
		}
		catch (NoSuchFieldException | IllegalAccessException | RuntimeException ignored) {
			return null;
		}
	}

	/**
	 * Deletes a directory tree.
	 * @param root directory to delete, may be {@code null}
	 */
	public static void deleteRecursively(Path root) {
		if (root == null || !Files.exists(root)) {
			return;
		}
		try (Stream<Path> paths = Files.walk(root)) {
			List<Path> entries = paths.sorted(Comparator.reverseOrder()).toList();
			for (Path path : entries) {
				delete(path);
			}
		}
		catch (IOException ignored) {
			LOGGER.log(Level.FINER, "Failed to delete recursively: {0}", ignored.getMessage());
		}
	}

	/**
	 * Deletes one path without propagating filesystem errors.
	 * @param path path to delete
	 */
	private static void delete(Path path) {
		try {
			Files.deleteIfExists(path);
		}
		catch (IOException ignored) {
			LOGGER.log(Level.FINER, "Failed to delete: {0}", ignored.getMessage());
		}
	}

}
