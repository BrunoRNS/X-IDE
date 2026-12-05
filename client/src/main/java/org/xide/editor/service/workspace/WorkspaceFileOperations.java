package org.xide.editor.service.workspace;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;

import org.xide.editor.dto.AllowedLanguageDTO;
import org.xide.editor.service.WorkspaceFileSupport;

/**
 * Filesystem operations used by the competition workspace explorer.
 *
 * @since v1.1.0
 * @author BrunoRNS
 */
public final class WorkspaceFileOperations {

	private WorkspaceFileOperations() {
	}

	public static Path createSourceFile(Path parent, String requestedName, AllowedLanguageDTO language,
			List<AllowedLanguageDTO> allowedLanguages) throws IOException {
		if (!allowedLanguages.contains(language)) {
			throw new IllegalArgumentException("This language is not allowed by the active competition.");
		}
		return Files.createFile(parent.resolve(WorkspaceFileSupport.sourceFileName(requestedName, language)));
	}

	public static Path createFolder(Path parent, String requestedName) throws IOException {
		return Files.createDirectory(parent.resolve(WorkspaceFileSupport.folderName(requestedName)));
	}

	public static Path rename(Path source, String requestedName, boolean directory,
			List<AllowedLanguageDTO> allowedLanguages) throws IOException {
		String name = WorkspaceFileSupport.folderName(requestedName);
		if (!directory && !WorkspaceFileSupport.isAllowedSourceFile(name, allowedLanguages)) {
			throw new IllegalArgumentException("The file extension is not allowed by the active competition.");
		}
		Path target = source.resolveSibling(name);
		Files.move(source, target);
		return target;
	}

	public static void delete(Path path) throws IOException {
		try (Stream<Path> paths = Files.walk(path)) {
			for (Path entry : paths.sorted(Comparator.reverseOrder()).toList()) {
				Files.delete(entry);
			}
		}
	}

	public static void copy(Path source, Path target) throws IOException {
		if (!Files.isDirectory(source)) {
			Files.copy(source, target);
			return;
		}
		Files.createDirectory(target);
		try (Stream<Path> children = Files.list(source)) {
			for (Path child : children.toList()) {
				copy(child, target.resolve(child.getFileName()));
			}
		}
	}

	public static boolean isAllowedWorkspaceItem(Path path, Path workspace, List<AllowedLanguageDTO> allowedLanguages) {
		Path root = workspace.toAbsolutePath().normalize();
		Path source = path.toAbsolutePath().normalize();
		if (!source.startsWith(root) || source.equals(root) || Files.isSymbolicLink(source)) {
			return false;
		}
		if (!Files.isDirectory(source)) {
			return Files.isRegularFile(source)
					&& WorkspaceFileSupport.isAllowedSourceFile(source.getFileName().toString(), allowedLanguages);
		}
		try (Stream<Path> paths = Files.walk(source)) {
			List<Path> entries = paths.toList();
			return entries.stream().noneMatch(Files::isSymbolicLink) && entries.stream()
				.filter(Files::isRegularFile)
				.allMatch(entry -> WorkspaceFileSupport.isAllowedSourceFile(entry.getFileName().toString(),
						allowedLanguages));
		}
		catch (IOException e) {
			return false;
		}
	}

}
