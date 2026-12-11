package org.xide.editor.ui;

import javax.swing.JTextArea;
import javax.swing.KeyStroke;
import javax.swing.text.DefaultEditorKit;

import io.simpleide.ui.io.IOPanel;

/**
 * SIMPLE-IDE I/O panel configured for whole-program input. The input area keeps line
 * breaks instead of submitting each line, so the complete text is sent at once with Test,
 * Debug or Submit.
 *
 * @since v1.1.0
 * @author BrunoRNS
 */
public final class EditorConsole {

	private static final int INPUT_ROWS = 8;

	private final IOPanel ioPanel = new IOPanel();

	public EditorConsole() {
		JTextArea input = ioPanel.getInputArea();
		// IOPanel binds Enter to its line-by-line submission. X-IDE sends the whole
		// input with the execution request, so Enter must insert a line break instead.
		input.getInputMap().put(KeyStroke.getKeyStroke("ENTER"), DefaultEditorKit.insertBreakAction);
		input.setRows(INPUT_ROWS);
		input.setToolTipText("Type the complete program input; it is sent all at once with Test, Debug or Submit.");
	}

	/**
	 * Returns the configured SIMPLE-IDE I/O panel.
	 * @return the I/O panel
	 */
	public IOPanel panel() {
		return ioPanel;
	}

	/**
	 * Returns the complete program input typed by the user.
	 * @return the input text, never {@code null}
	 */
	public String inputText() {
		return ioPanel.getInputText();
	}

}
