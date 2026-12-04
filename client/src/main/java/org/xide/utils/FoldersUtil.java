package org.xide.utils;

import java.nio.file.Files;
import java.nio.file.Path;

public class FoldersUtil {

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
