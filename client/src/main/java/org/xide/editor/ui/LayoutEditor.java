package org.xide.editor.ui;

import java.awt.BorderLayout;

import javax.swing.JPanel;

public class LayoutEditor extends JPanel {

	public LayoutEditor() {
		super(new BorderLayout());
		Editor editor = new Editor();
		add(editor, BorderLayout.CENTER);
	}

}
