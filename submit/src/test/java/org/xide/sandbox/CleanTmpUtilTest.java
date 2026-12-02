package org.xide.sandbox;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class CleanTmpUtilTest {

	@Test
	void removesEntriesOwnedByTheSandboxUser(@TempDir Path root) throws Exception {
		Assumptions.assumeTrue(Files.getFileStore(root).supportsFileAttributeView("posix"));
		Path file = Files.createFile(root.resolve("leftover.txt"));
		Path directory = Files.createDirectories(root.resolve("leftover-dir"));
		Files.createFile(directory.resolve("nested.txt"));
		int uid = ((Number) Files.getAttribute(file, "unix:uid")).intValue();

		CleanTmpUtil.clean(root, uid, root);

		assertFalse(Files.exists(file));
		assertFalse(Files.exists(directory));
		assertTrue(Files.exists(root));
	}

	@Test
	void ignoresAPathThatIsNotADirectory(@TempDir Path root) throws Exception {
		Path file = Files.createFile(root.resolve("not-a-directory"));

		CleanTmpUtil.clean(file, 65_534, root);

		assertTrue(Files.exists(file));
	}

}
