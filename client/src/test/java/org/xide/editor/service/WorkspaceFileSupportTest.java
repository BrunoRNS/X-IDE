package org.xide.editor.service;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import org.xide.editor.dto.AllowedLanguageDTO;

/**
 * Unit tests for competition language restrictions and workspace name validation.
 *
 * @since v1.1.0
 * @author BrunoRNS
 */
class WorkspaceFileSupportTest {

	private static final AllowedLanguageDTO JAVA = new AllowedLanguageDTO("java", "Java", ".java");

	private static final AllowedLanguageDTO PYTHON = new AllowedLanguageDTO("python", "Python 3", ".py");

	@Test
	void createsFilesWithOnlyTheSelectedCompetitionLanguageExtension() {
		assertEquals("Solution.java", WorkspaceFileSupport.sourceFileName("Solution", JAVA));
		assertEquals("solution.PY", WorkspaceFileSupport.sourceFileName("solution.PY", PYTHON));
		assertTrue(WorkspaceFileSupport.isAllowedSourceFile("Solution.JAVA", List.of(JAVA)));
		assertFalse(WorkspaceFileSupport.isAllowedSourceFile("solution.py", List.of(JAVA)));
		assertFalse(WorkspaceFileSupport.isAllowedSourceFile("notes.txt", List.of(JAVA, PYTHON)));
	}

	@Test
	void rejectsMismatchedExtensionsAndPaths() {
		assertThrows(IllegalArgumentException.class, () -> WorkspaceFileSupport.sourceFileName("Main.py", JAVA));
		assertThrows(IllegalArgumentException.class, () -> WorkspaceFileSupport.sourceFileName("../Main", JAVA));
		assertThrows(IllegalArgumentException.class, () -> WorkspaceFileSupport.sourceFileName(".java", JAVA));
		assertThrows(IllegalArgumentException.class, () -> WorkspaceFileSupport.folderName("../escape"));
	}

	@Test
	void validatesFolderNamesAndUsesTheVisibleWorkspaceDirectory() throws Exception {
		assertEquals("algorithms", WorkspaceFileSupport.folderName("algorithms"));
		Folder folder = new Folder();
		var workspace = folder.getTempFolder();
		try {
			assertEquals("My Workspace", workspace.getFileName().toString());
		}
		finally {
			folder.close();
		}
		assertFalse(java.nio.file.Files.exists(workspace));
	}

}
