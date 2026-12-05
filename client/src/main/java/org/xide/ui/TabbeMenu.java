package org.xide.ui;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Image;
import java.awt.Insets;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.net.URL;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.ImageIcon;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTabbedPane;
import javax.swing.SwingConstants;
import javax.swing.plaf.basic.BasicTabbedPaneUI;

import org.xide.actions.EndSession;
import org.xide.ui.menu.About;
import org.xide.ui.menu.Editor;
import org.xide.ui.menu.Problems;
import org.xide.ui.menu.Settings;

import io.simpleide.ui.ThemePalette;
import io.simpleide.ui.menubar.ThemeManager;

/**
 * Main exam panel: header with branding and an "End session" button
 * ({@link org.xide.actions.EndSession}) plus a tabbed area with About, Editor, and
 * Problems tabs, with custom flat tab styling.
 *
 * @since v1.0.0
 * @author LuisOtavio13
 */
public final class TabbeMenu extends JPanel {

	public static final Color ACCENT_COLOR = new Color(210, 28, 43);

	private static final long serialVersionUID = 1L;

	private final JTabbedPane tabs = new JTabbedPane();

	private About aboutPage;

	private Editor editorPage;

	private Settings settingsPage;

	public TabbeMenu() {
		super(new BorderLayout());
		add(createHeader(), BorderLayout.NORTH);
		add(createTabs(), BorderLayout.CENTER);
	}

	private JPanel createHeader() {
		JPanel header = new JPanel(new BorderLayout());
		header.setBorder(BorderFactory.createCompoundBorder(new ThemeBorder(0, 0, 1, 0),
				BorderFactory.createEmptyBorder(12, 20, 12, 20)));

		JPanel brand = new JPanel();
		brand.setOpaque(false);
		brand.setLayout(new BoxLayout(brand, BoxLayout.X_AXIS));
		brand.add(new JLabel(loadLogo(44)));
		brand.add(Box.createHorizontalStrut(14));

		JPanel names = new JPanel();
		names.setOpaque(false);
		names.setLayout(new BoxLayout(names, BoxLayout.Y_AXIS));

		JLabel title = new JLabel("X-IDE");

		JLabel subtitle = new JLabel("Exam environment");

		names.add(title);
		names.add(Box.createVerticalStrut(2));
		names.add(subtitle);
		brand.add(names);
		header.add(brand, BorderLayout.WEST);

		JButton endButton = new PrimaryButton("End session");
		endButton.setToolTipText("End the exam session and return to the login screen");
		endButton.addActionListener(new EndSession());

		JPanel actions = new JPanel();
		actions.setOpaque(false);
		actions.setLayout(new BoxLayout(actions, BoxLayout.Y_AXIS));
		actions.add(Box.createVerticalGlue());
		actions.add(endButton);
		actions.add(Box.createVerticalGlue());
		header.add(actions, BorderLayout.EAST);

		return header;
	}

	private JTabbedPane createTabs() {
		tabs.setUI(new ModernTabbedPaneUI());
		tabs.setBorder(BorderFactory.createEmptyBorder());

		aboutPage = new About();
		addTab("About", aboutPage);
		editorPage = new Editor();
		addTab("Editor", editorPage);
		addTab("Problems", new Problems());
		settingsPage = new Settings();
		addTab("Settings", settingsPage);

		return tabs;
	}

	private void addTab(String title, JComponent page) {
		page.setOpaque(true);
		page.setBorder(BorderFactory.createEmptyBorder(24, 28, 24, 28));

		JScrollPane scroll = new JScrollPane(page, JScrollPane.VERTICAL_SCROLLBAR_AS_NEEDED,
				JScrollPane.HORIZONTAL_SCROLLBAR_AS_NEEDED);
		scroll.setBorder(BorderFactory.createEmptyBorder());
		tabs.addTab(title, scroll);
		int index = tabs.getTabCount() - 1;

		JLabel label = new JLabel(title, SwingConstants.CENTER);
		label.setBorder(BorderFactory.createEmptyBorder(8, 16, 8, 16));
		label.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
		tabs.setTabComponentAt(index, label);
	}

	public void close() {
		if (aboutPage != null) {
			aboutPage.close();
		}
		if (editorPage != null) {
			editorPage.close();
		}
		if (settingsPage != null) {
			settingsPage.close();
		}
	}

	private ImageIcon loadLogo(int height) {
		URL location = getClass().getResource("/org/xide/ui/logo.png");
		if (location == null) {
			return new ImageIcon();
		}
		ImageIcon source = new ImageIcon(location);
		int width = Math.max(1, source.getIconWidth() * height / Math.max(1, source.getIconHeight()));
		Image scaled = source.getImage().getScaledInstance(width, height, Image.SCALE_SMOOTH);
		return new ImageIcon(scaled);
	}

	/**
	 * Custom {@link javax.swing.plaf.basic.BasicTabbedPaneUI} rendering flat tabs with an
	 * accent underline for the selected tab, rounded hover backgrounds, and no focus
	 * border.
	 *
	 * @since v1.0.0
	 * @author LuisOtavio13
	 */
	private static final class ModernTabbedPaneUI extends BasicTabbedPaneUI {

		private ThemePalette palette() {
			return ThemeManager.getInstance().currentPalette();
		}

		@Override
		protected void installDefaults() {
			super.installDefaults();
			tabAreaInsets = new Insets(6, 12, 0, 12);
			tabInsets = new Insets(8, 16, 8, 16);
			selectedTabPadInsets = new Insets(0, 0, 0, 0);
			contentBorderInsets = new Insets(0, 0, 0, 0);
		}

		@Override
		protected void paintTabArea(Graphics graphics, int tabPlacement, int selectedIndex) {
			Insets insets = tabPane.getInsets();
			int x = insets.left;
			int y = insets.top;
			int width = tabPane.getWidth() - insets.left - insets.right;
			int height = maxTabHeight + tabAreaInsets.top + tabAreaInsets.bottom;

			Graphics2D background = (Graphics2D) graphics.create();
			background.setColor(palette().tabBackground());
			background.fillRect(x, y, width, height);
			background.setColor(palette().border());
			background.drawLine(x, y + height - 1, x + width - 1, y + height - 1);
			background.dispose();

			super.paintTabArea(graphics, tabPlacement, selectedIndex);

			if (selectedIndex >= 0 && selectedIndex < tabPane.getTabCount()) {
				Rectangle bounds = tabPane.getBoundsAt(selectedIndex);
				if (bounds != null && bounds.width > 28) {
					Graphics2D underline = (Graphics2D) graphics.create();
					underline.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
					underline.setColor(palette().tabUnderline());
					underline.fillRoundRect(bounds.x + 20, bounds.y + bounds.height - 8, bounds.width - 40, 3, 3, 3);
					underline.dispose();
				}
			}
		}

		@Override
		protected void paintTabBackground(Graphics graphics, int tabPlacement, int tabIndex, int x, int y, int width,
				int height, boolean isSelected) {
			if (!isSelected && getRolloverTab() == tabIndex) {
				Graphics2D hover = (Graphics2D) graphics.create();
				hover.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
				hover.setColor(palette().buttonHoverBackground());
				hover.fillRoundRect(x + 4, y + 2, width - 8, height - 4, 10, 10);
				hover.dispose();
			}
		}

		@Override
		protected void paintTabBorder(Graphics graphics, int tabPlacement, int tabIndex, int x, int y, int width,
				int height, boolean isSelected) {
			// Intentionally empty: only the accent underline marks the selection.
		}

		@Override
		protected void paintFocusIndicator(Graphics graphics, int tabPlacement, Rectangle[] rects, int tabIndex,
				Rectangle iconRect, Rectangle textRect, boolean isSelected) {
			// No dotted focus rectangle.
		}

		@Override
		protected void paintContentBorder(Graphics graphics, int tabPlacement, int selectedIndex) {
			// The divider is painted by paintTabArea.
		}

	}

}
