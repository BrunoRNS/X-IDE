package org.xide.editor.service;

import java.nio.file.Files;
import java.nio.file.Path;

import org.xide.utils.FoldersUtil;

public class Folder implements AutoCloseable {

	private Path tempFolder;

	public Folder() {
		this.tempFolder = createTempFolder();
	}

	private Path createTempFolder() {
		try {
			return Files.createTempDirectory("xide");
		}
		catch (Exception e) {
			e.printStackTrace();
			return null;
		}
	}

	private void deleteTempFolder() {
		try {
			FoldersUtil.deleteFolder(tempFolder);
		}
		catch (Exception e) {
			e.printStackTrace();
		}
	}

	@Override
	public void close() throws Exception {
		if (tempFolder != null) {
			deleteTempFolder();
		}
	}

	public Path getTempFolder() {
		return tempFolder;
	}

}
