package org.xide.ui;

import java.awt.Component;
import java.awt.Graphics;
import java.awt.Insets;
import java.awt.Rectangle;

import javax.swing.border.AbstractBorder;

import io.simpleide.ui.menubar.ThemeManager;

/**
 * Swing border that paints with the currently selected SIMPLE-IDE theme palette.
 *
 * @since v1.1.0
 * @author BrunoRNS
 */
public final class ThemeBorder extends AbstractBorder {

	private static final long serialVersionUID = 1L;

	private final Insets insets;

	public ThemeBorder(int top, int left, int bottom, int right) {
		insets = new Insets(top, left, bottom, right);
	}

	@Override
	public Insets getBorderInsets(Component component, Insets target) {
		target.set(insets.top, insets.left, insets.bottom, insets.right);
		return target;
	}

	@Override
	public void paintBorder(Component component, Graphics graphics, int x, int y, int width, int height) {
		Graphics copy = graphics.create();
		copy.setColor(ThemeManager.getInstance().currentPalette().border());
		Rectangle bounds = new Rectangle(x, y, width, height);
		for (int offset = 0; offset < insets.top; offset++) {
			copy.drawLine(bounds.x, bounds.y + offset, bounds.x + bounds.width - 1, bounds.y + offset);
		}
		for (int offset = 0; offset < insets.left; offset++) {
			copy.drawLine(bounds.x + offset, bounds.y, bounds.x + offset, bounds.y + bounds.height - 1);
		}
		for (int offset = 0; offset < insets.bottom; offset++) {
			copy.drawLine(bounds.x, bounds.y + bounds.height - 1 - offset, bounds.x + bounds.width - 1,
					bounds.y + bounds.height - 1 - offset);
		}
		for (int offset = 0; offset < insets.right; offset++) {
			copy.drawLine(bounds.x + bounds.width - 1 - offset, bounds.y, bounds.x + bounds.width - 1 - offset,
					bounds.y + bounds.height - 1);
		}
		copy.dispose();
	}

}
