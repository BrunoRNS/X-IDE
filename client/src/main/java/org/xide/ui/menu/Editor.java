package org.xide.ui.menu;

import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.Rectangle;

import javax.swing.JPanel;
import javax.swing.Scrollable;

import org.xide.editor.ui.LayoutEditor;

/**
 * Placeholder panel for the "Editor" tab of the main exam frame.
 *
 * @since v1.0.0
 * @author LuisOtavio13
 */
public final class Editor extends JPanel implements Scrollable {

	private static final long serialVersionUID = 1L;

	private final LayoutEditor layoutEditor;

	public Editor() {
		super(new BorderLayout());
		layoutEditor = new LayoutEditor();
		add(layoutEditor, BorderLayout.CENTER);
	}

	public void close() {
		layoutEditor.close();
	}

	@Override
	public Dimension getPreferredScrollableViewportSize() {
		return getPreferredSize();
	}

	@Override
	public int getScrollableUnitIncrement(Rectangle visibleRect, int orientation, int direction) {
		return 16;
	}

	@Override
	public int getScrollableBlockIncrement(Rectangle visibleRect, int orientation, int direction) {
		return Math.max(16, visibleRect.height - 16);
	}

	@Override
	public boolean getScrollableTracksViewportWidth() {
		return true;
	}

	@Override
	public boolean getScrollableTracksViewportHeight() {
		return true;
	}

}
