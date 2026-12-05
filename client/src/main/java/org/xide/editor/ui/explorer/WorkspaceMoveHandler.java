package org.xide.editor.ui.explorer;

import java.io.IOException;
import java.nio.file.Path;

/**
 * Keeps the active editor synchronized with workspace file moves.
 *
 * @since v1.1.0
 * @author BrunoRNS
 */
public interface WorkspaceMoveHandler {

	Path beforeMove(Path source) throws IOException;

	void afterMove(Path source, Path target, Path openFile);

	void beforeDelete(Path path);

}
