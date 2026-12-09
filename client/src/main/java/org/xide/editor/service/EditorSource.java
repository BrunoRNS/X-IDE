package org.xide.editor.service;

import java.nio.file.Path;
import java.util.Objects;

/**
 * Immutable snapshot of the source file currently open in the editor.
 *
 * @param path open file path
 * @param code editor contents at the time the snapshot was taken
 * @since v1.1.0
 * @author BrunoRNS
 */
public record EditorSource(Path path, String code) {

	public EditorSource {
		Objects.requireNonNull(path, "path");
		code = code == null ? "" : code;
	}

}
