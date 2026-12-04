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
 * A fresh directory is created when the folder is instantiated and is removed when the
 * folder is closed, so files written to the tree do not survive the editor session.
 *
 * @since v1.1.0
 * @author LuisOtavio13
 */
public final class Folder implements AutoCloseable {

	private static final Logger LOGGER = LoggerFactory.getLogger(Folder.class);

	private final Path tempFolder;

	public Folder() {
		this.tempFolder = createTempFolder();
	}

	private Path createTempFolder() {
		try {
			return Files.createTempDirectory("xide");
		}
		catch (IOException e) {
			LOGGER.error("Could not create the temporary folder of the editor", e);
			return null;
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
		return tempFolder;
	}

}
