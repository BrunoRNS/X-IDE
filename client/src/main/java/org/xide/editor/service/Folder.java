package org.xide.editor.service;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.xide.utils.FoldersUtil;

/**
 * Temporary folder that backs the file tree of the editor tab.
 *
 * <p>
 * A fresh temporary directory containing the user-facing {@code My Workspace} directory
 * is created for each session and removed when the folder is closed.
 *
 * @since v1.1.0
 * @author LuisOtavio13
 */
public final class Folder implements AutoCloseable {

	private static final Logger LOGGER = LoggerFactory.getLogger(Folder.class);

	private final Path tempFolder;

	private final Path workspaceFolder;

	public Folder() throws IOException {
		tempFolder = Files.createTempDirectory("xide");
		try {
			workspaceFolder = Files.createDirectory(tempFolder.resolve("My Workspace"));
		}
		catch (IOException e) {
			try {
				FoldersUtil.deleteFolder(tempFolder);
			}
			catch (Exception cleanupError) {
				e.addSuppressed(cleanupError);
			}
			throw e;
		}
	}

	private void deleteTempFolder() {
		try {
			FoldersUtil.deleteFolder(tempFolder);
		}
		catch (Exception e) {
			LOGGER.error("Could not delete the temporary folder {}", tempFolder, e);
		}
	}

	@Override
	public void close() {
		if (tempFolder != null) {
			deleteTempFolder();
		}
	}

	public Path getTempFolder() {
		return workspaceFolder;
	}

}
