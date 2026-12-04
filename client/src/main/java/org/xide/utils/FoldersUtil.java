package org.xide.utils;

import java.nio.file.Files;
import java.nio.file.Path;

/**
 * File system helpers for the folders managed by the client, such as the temporary folder
 * that backs the editor file tree.
 *
 * @since v1.1.0
 * @author LuisOtavio13
 */
public final class FoldersUtil {

	private FoldersUtil() {
	}

	/**
	 * Deletes a folder and everything inside it, including nested files and directories.
	 * @param path root folder to delete
	 */
	public static void deleteFolder(Path path) {
		try {
			Files.walk(path).sorted(java.util.Comparator.reverseOrder()).forEach(p -> {
				try {
					Files.deleteIfExists(p);
				}
				catch (Exception e) {
					e.printStackTrace();
				}
			});
		}
		catch (Exception e) {
			e.printStackTrace();
		}
	}

}
