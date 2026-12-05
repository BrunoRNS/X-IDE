package org.xide.frame;

import java.awt.BorderLayout;

import javax.swing.BorderFactory;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JProgressBar;
import javax.swing.SwingConstants;

import io.simpleide.ui.menubar.ThemeManager;

/**
 * Shown while the client establishes its initial server connection.
 *
 * @since v1.0.0
 * @author LuisOtavio13
 */
public final class LoadingFrame extends JFrame {

	private static final long serialVersionUID = 1L;

	public LoadingFrame() {
		setTitle("X-IDE - Connecting");
		setDefaultCloseOperation(JFrame.DO_NOTHING_ON_CLOSE);
		setResizable(false);
		createContent();
		applyTheme();
		finishLayout();
	}

	private void applyTheme() {
		ThemeManager.getInstance().register(this);
	}

	private void createContent() {
		JPanel content = new JPanel(new BorderLayout(0, 18));
		content.setBorder(BorderFactory.createEmptyBorder(32, 40, 32, 40));
		content.add(createMessage(), BorderLayout.CENTER);
		content.add(createProgressBar(), BorderLayout.SOUTH);
		setContentPane(content);
	}

	private JLabel createMessage() {
		JLabel message = new JLabel("Connecting to the exam server…", SwingConstants.CENTER);
		return message;
	}

	private JProgressBar createProgressBar() {
		JProgressBar progress = new JProgressBar();
		progress.setIndeterminate(true);
		return progress;
	}

	private void finishLayout() {
		pack();
		setLocationRelativeTo(null);
	}

}
