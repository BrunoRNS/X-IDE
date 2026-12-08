package org.xide.editor.service;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.xide.utils.FoldersUtil;

/**
 * Temporary directories backing the editor tab.
 *
 * <p>
 * The workspace is a named child directory of a private temporary directory. Closing this
 * object removes both.
 *
 * @since v1.1.0
 * @author LuisOtavio13
 */
public final class Folder implements AutoCloseable {

	private static final Logger LOGGER = LoggerFactory.getLogger(Folder.class);

	private final Path temporaryFolder;

	private final Path workspace;

	public Folder() throws IOException {
		Path createdTemporaryFolder = Files.createTempDirectory("xide");
		Path createdWorkspace;
		try {
			createdWorkspace = Files.createDirectory(createdTemporaryFolder.resolve("My Workspace"));
		}
		catch (IOException error) {
			try {
				FoldersUtil.deleteFolder(createdTemporaryFolder);
			}
			catch (Exception cleanupError) {
				error.addSuppressed(cleanupError);
			}
			throw error;
		}
		temporaryFolder = createdTemporaryFolder;
		workspace = createdWorkspace;
	}

	private void deleteTemporaryFolder() {
		try {
			FoldersUtil.deleteFolder(temporaryFolder);
		}
		catch (Exception e) {
			LOGGER.error("Could not delete the temporary workspace {}", temporaryFolder, e);
		}
	}

	@Override
	public void close() {
		deleteTemporaryFolder();
	}

	public Path getWorkspace() {
		return workspace;
	}

}
