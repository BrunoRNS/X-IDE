package org.xide.ui.menu;

import javax.swing.JPanel;

import org.xide.editor.ui.LayoutEditor;

/**
 * Placeholder panel for the "Editor" tab of the main exam frame.
 *
 * @since v1.0.0
 * @author LuisOtavio13
 */
public class Editor extends JPanel {

	private static final long serialVersionUID = 1L;

	public Editor() {
		super();
		LayoutEditor layoutEditor = new LayoutEditor();
		add(layoutEditor);
	}

}
