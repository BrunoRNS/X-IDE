package org.xide.ui.menu;

import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.Rectangle;
import java.util.function.Consumer;

import javax.swing.JPanel;
import javax.swing.Scrollable;

import io.simpleide.settings.IdeSettings;
import io.simpleide.settings.SettingsService;
import io.simpleide.ui.menubar.ThemeManager;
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
public final class Settings extends JPanel implements Scrollable, AutoCloseable {

	private static final long serialVersionUID = 1L;

	private final transient SettingsService settingsService;

	private final transient Consumer<IdeSettings> settingsListener;

	public Settings() {
		super(new BorderLayout());
		settingsService = SettingsService.getInstance();
		settingsListener = this::applySettings;
		applySettings(settingsService.getSettings());
		SettingsPanel panel = new SettingsPanel();
		add(panel, BorderLayout.CENTER);
		settingsService.addListener(settingsListener);
	}

	private void applySettings(IdeSettings settings) {
		ThemeManager manager = ThemeManager.getInstance();
		boolean fontsChanged = manager.setFonts(settings.getUiFontFamily(), settings.getUiFontSize(),
				settings.getEditorFontFamily(), settings.getEditorFontSize());
		if (fontsChanged) {
			manager.refreshFonts();
		}
		ThemeManager.ThemeType theme = IdeSettings.parseTheme(settings.getTheme());
		ThemeManager.ThemeType currentTheme = theme == null ? manager.getCurrentTheme() : theme;
		if (currentTheme != manager.getCurrentTheme()) {
			manager.setTheme(currentTheme);
		}
	}

	@Override
	public void close() {
		settingsService.removeListener(settingsListener);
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
