package org.xide.editor.ui.explorer;

import java.nio.file.Path;

public record WorkspaceEntry(Path path, String name, boolean directory) {

	@Override
	public String toString() {
		return name;
	}

}
