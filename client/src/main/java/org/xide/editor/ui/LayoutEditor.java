package org.xide.editor.ui;

import java.awt.BorderLayout;

import javax.swing.JPanel;

/**
 * Layout container of the editor tab, which hosts the file tree and the text editor of
 * {@link Editor} in the center of the panel.
 *
 * @since v1.1.0
 * @author LuisOtavio13
 */
public final class LayoutEditor extends JPanel {

	private static final long serialVersionUID = 1L;

	private final Editor editor;

	public LayoutEditor() {
		super(new BorderLayout());
		editor = new Editor();
		add(editor, BorderLayout.CENTER);
	}

	public void close() {
		editor.close();
	}

}
