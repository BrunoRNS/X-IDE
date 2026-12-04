package org.xide.ui.menu;

import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.Rectangle;

import javax.swing.JPanel;
import javax.swing.Scrollable;

import io.simpleide.ui.sidebar.SettingsPanel;

/**
 * "Settings" tab panel of the exam environment.
 *
 * <p>
 * Hosts the SIMPLE-IDE {@link SettingsPanel}, which edits the persistent application
 * settings (theme, interface and editor fonts, editor options and shortcuts). The tab
 * fills the viewport of the {@link javax.swing.JScrollPane} installed by
 * {@link org.xide.ui.TabbeMenu}, and the settings panel keeps its own vertical scroll.
 *
 * @since v1.1.0
 */
public final class Settings extends JPanel implements Scrollable {

	private static final long serialVersionUID = 1L;

	public Settings() {
		super(new BorderLayout());
		add(new SettingsPanel(), BorderLayout.CENTER);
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
