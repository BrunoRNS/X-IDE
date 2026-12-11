package org.xide.ui;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.RoundRectangle2D;

import javax.swing.BorderFactory;
import javax.swing.JEditorPane;
import javax.swing.JPanel;

import org.commonmark.node.Node;
import org.commonmark.parser.Parser;
import org.commonmark.renderer.html.HtmlRenderer;

/**
 * Rounded panel rendering Markdown content as HTML in a read-only editor pane, on a
 * custom background color. Picks a contrasting text color automatically when none is
 * given.
 *
 * @since v1.0.0
 * @author LuisOtavio13
 */
public final class Container extends JPanel {

	private static final long serialVersionUID = 1L;

	private static final Parser PARSER = Parser.builder().build();

	private static final HtmlRenderer RENDERER = HtmlRenderer.builder().build();

	private final JEditorPane editor;

	private String markdown;

	public Container(String markdown, Color color) {
		this(markdown, color, isLight(color) ? new Color(34, 41, 52) : Color.WHITE);
	}

	public Container(String markdown, Color color, Color textColor) {
		setLayout(new BorderLayout());
		setOpaque(false);
		setBackground(color);
		setForeground(textColor);

		editor = new JEditorPane("text/html", "");
		editor.setEditable(false);
		editor.setOpaque(false);
		editor.setBorder(BorderFactory.createEmptyBorder(16, 20, 16, 20));

		add(editor, BorderLayout.CENTER);
		setMarkdown(markdown);
	}

	/**
	 * Replaces the rendered Markdown content without recreating the container.
	 * @param markdown new Markdown content
	 */
	public void setMarkdown(String markdown) {
		this.markdown = markdown == null ? "" : markdown;
		renderMarkdown();
		revalidate();
		repaint();
	}

	private void renderMarkdown() {
		Node document = PARSER.parse(markdown);
		String html = RENDERER.render(document);

		String fullHtml = "<html><body style='color:" + toHex(getForeground()) + "; margin:0;'>" + html
				+ "</body></html>";

		editor.setText(fullHtml);
		editor.setCaretPosition(0);
	}

	@Override
	public void setForeground(Color foreground) {
		super.setForeground(foreground);
		if (editor != null && markdown != null) {
			renderMarkdown();
		}
	}

	private static boolean isLight(Color background) {
		return (0.299 * background.getRed() + 0.587 * background.getGreen() + 0.114 * background.getBlue()) > 160;
	}

	private static String toHex(Color value) {
		return String.format("#%02x%02x%02x", value.getRed(), value.getGreen(), value.getBlue());
	}

	@Override
	protected void paintComponent(Graphics g) {
		super.paintComponent(g);
		Graphics2D gr = (Graphics2D) g;
		gr.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);

		gr.setColor(getBackground());
		RoundRectangle2D.Double ret = new RoundRectangle2D.Double(0, 0, getWidth(), getHeight(), 20, 20);
		gr.fill(ret);

		gr.clip(ret);
	}

}
