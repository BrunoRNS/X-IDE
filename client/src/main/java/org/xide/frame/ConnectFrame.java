package org.xide.frame;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Image;
import java.awt.Insets;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.ImageIcon;
import javax.swing.JButton;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import javax.swing.border.CompoundBorder;

import org.xide.actions.ConnectServer;
import org.xide.ui.ThemeBorder;

import io.simpleide.ui.menubar.ThemeManager;

/**
 * Swing frame shown first, asking for the server IP address to connect to. Exposes a
 * {@link java.util.concurrent.CompletableFuture} that completes with the chosen secure
 * WebSocket endpoint when the user submits or cancels.
 *
 * @since v1.0.0
 * @author LuisOtavio13
 */
public final class ConnectFrame extends JFrame {

	private static final long serialVersionUID = 1L;

	private final transient CompletableFuture<String> endpointSelection = new CompletableFuture<>();

	private JLabel message;

	private JTextField jTextField;

	public ConnectFrame() {
		setTitle("X-IDE - Connect");
		setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
		setResizable(false);
		createContent();
		applyTheme();
		finishLayout();
	}

	private void applyTheme() {
		ThemeManager.getInstance().register(this);
	}

	private void createContent() {
		JPanel background = createBackground();
		background.add(createCard(), BorderLayout.CENTER);
		setContentPane(background);
	}

	private JPanel createBackground() {
		JPanel background = new JPanel(new BorderLayout());
		background.setBorder(BorderFactory.createEmptyBorder(24, 24, 24, 24));
		return background;
	}

	private JPanel createCard() {
		JPanel card = new JPanel();
		card.setLayout(new BoxLayout(card, BoxLayout.Y_AXIS));
		card.setBorder(
				new CompoundBorder(new ThemeBorder(1, 1, 1, 1), BorderFactory.createEmptyBorder(24, 32, 28, 32)));

		card.add(createLogo());
		card.add(Box.createVerticalStrut(12));
		card.add(createTitle());
		card.add(Box.createVerticalStrut(6));
		card.add(createSubtitle());
		card.add(Box.createVerticalStrut(28));
		card.add(createFieldLabel("Server IP address"));
		card.add(Box.createVerticalStrut(8));
		card.add(createAddressField());
		card.add(Box.createVerticalStrut(10));
		card.add(createMessageLabel());
		card.add(Box.createVerticalStrut(12));
		card.add(createActionButton());
		return card;
	}

	private JLabel createLogo() {
		ImageIcon source = new ImageIcon(getClass().getResource("/org/xide/ui/logo.png"));
		Image logo = source.getImage().getScaledInstance(190, 107, Image.SCALE_SMOOTH);
		JLabel logoLabel = new JLabel(new ImageIcon(logo));
		logoLabel.setAlignmentX(CENTER_ALIGNMENT);
		return logoLabel;
	}

	private JLabel createTitle() {
		JLabel title = new JLabel("Connect to your server");
		title.setAlignmentX(CENTER_ALIGNMENT);
		return title;
	}

	private JLabel createSubtitle() {
		JLabel subtitle = new JLabel("Enter your X-IDE server address to get started.");
		subtitle.setAlignmentX(CENTER_ALIGNMENT);
		return subtitle;
	}

	private JLabel createFieldLabel(String text) {
		JLabel label = new JLabel(text);
		label.setAlignmentX(LEFT_ALIGNMENT);
		return label;
	}

	private JTextField createAddressField() {
		jTextField = new PlaceholderTextField("Example: 192.168.1.50");
		jTextField.setColumns(24);
		jTextField.setToolTipText("Enter the server's IPv4 address");
		jTextField.setBorder(
				new CompoundBorder(new ThemeBorder(1, 1, 1, 1), BorderFactory.createEmptyBorder(10, 12, 10, 12)));
		jTextField.setMaximumSize(new Dimension(Integer.MAX_VALUE, 44));
		jTextField.setAlignmentX(LEFT_ALIGNMENT);
		return jTextField;
	}

	private JLabel createMessageLabel() {
		message = new JLabel();
		message.setVisible(false);
		message.setAlignmentX(LEFT_ALIGNMENT);
		return message;
	}

	private JButton createActionButton() {
		JButton button = new JButton("Connect");
		button.setOpaque(true);
		button.setFocusPainted(false);
		button.setBorder(BorderFactory.createEmptyBorder(12, 16, 12, 16));
		button.setMaximumSize(new Dimension(Integer.MAX_VALUE, 46));
		button.setAlignmentX(LEFT_ALIGNMENT);
		button.addActionListener(new ConnectServer());
		return button;
	}

	private void finishLayout() {
		pack();
		setLocationRelativeTo(null);
	}

	public void setMessage(String message2) {
		SwingUtilities.invokeLater(() -> {
			message.setText(message2);
			message.setVisible(true);
			message.revalidate();
			message.repaint();
		});
	}

	public void showMessage() {
		message.setVisible(true);
	}

	public String getTextField() {
		return jTextField.getText();
	}

	public String awaitEndpoint() throws InterruptedException, ExecutionException {
		return endpointSelection.get();
	}

	public void setEndpoint(String endpoint2) {
		endpointSelection.complete(endpoint2);
	}

	/**
	 * Text field that paints a gray placeholder hint when empty and unfocused.
	 * Package-private helper used by {@link ConnectFrame}.
	 *
	 * @since v1.0.0
	 * @author LuisOtavio13
	 */
	public static class PlaceholderTextField extends JTextField {

		private static final long serialVersionUID = 1L;

		private final String placeholder;

		public PlaceholderTextField(String placeholder) {
			this.placeholder = placeholder;
		}

		@Override
		protected void paintComponent(Graphics graphics) {
			super.paintComponent(graphics);
			if (getText().isEmpty()) {
				Graphics2D copy = (Graphics2D) graphics.create();
				Color placeholderColor = javax.swing.UIManager.getColor("TextField.inactiveForeground");
				copy.setColor(placeholderColor == null ? Color.GRAY : placeholderColor);
				FontMetrics metrics = copy.getFontMetrics();
				Insets insets = getInsets();
				int y = (getHeight() - metrics.getHeight()) / 2 + metrics.getAscent();
				copy.drawString(placeholder, insets.left, y);
				copy.dispose();
			}
		}

	}

}
