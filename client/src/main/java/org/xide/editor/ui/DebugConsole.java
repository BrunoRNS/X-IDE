package org.xide.editor.ui;

import org.xide.editor.service.DebugEvent;

import io.simpleide.language.io.OutputType;
import io.simpleide.ui.io.IOPanel;

/**
 * Renders remote debug session output in the SIMPLE-IDE I/O panel.
 *
 * @since v1.1.0
 * @author BrunoRNS
 */
public final class DebugConsole {

	private final transient IOPanel ioPanel;

	public DebugConsole(IOPanel ioPanel) {
		this.ioPanel = ioPanel;
	}

	/** Clears the console and switches it to debug mode. */
	public void beginSession() {
		ioPanel.clearOutput();
		ioPanel.setDebugMode(true);
		ioPanel.getRunControls().setVisible(false);
		appendDebug("Starting remote debug session...");
	}

	/** Reports that the remote session started. */
	public void sessionStarted() {
		appendDebug("Remote debug session started.");
	}

	/**
	 * Prints one debug event.
	 * @param event event received from the server
	 * @return whether the event ended the session
	 */
	public boolean renderEvent(DebugEvent event) {
		if (event.output() != null && !event.output().isEmpty()) {
			ioPanel.appendLine(OutputType.OUTPUT, event.output());
		}
		if (event.message() != null && !event.message().isBlank()) {
			OutputType type = "error".equalsIgnoreCase(event.state()) || "timeout".equalsIgnoreCase(event.state())
					? OutputType.ERROR : OutputType.DEBUG;
			ioPanel.appendLine(type, event.message());
		}
		if (event.terminal()) {
			return true;
		}
		if (event.output() == null && (event.message() == null || event.message().isBlank())) {
			appendDebug("Debug state: " + event.state() + ".");
		}
		return false;
	}

	/**
	 * Reports an accepted control command.
	 * @param action sent debug action
	 */
	public void commandSent(String action) {
		appendDebug("Debug command sent: " + action + ".");
	}

	/** Restores the I/O panel to its normal execution mode. */
	public void finishMode() {
		ioPanel.setDebugMode(false);
		ioPanel.getRunControls().setVisible(false);
		ioPanel.revalidate();
		ioPanel.repaint();
	}

	/**
	 * Prints a debug message.
	 * @param message message to print
	 */
	public void appendDebug(String message) {
		ioPanel.appendLine(OutputType.DEBUG, message);
	}

	/**
	 * Prints an error message when it is not blank.
	 * @param message error message
	 */
	public void appendError(String message) {
		if (message != null && !message.isBlank()) {
			ioPanel.appendLine(OutputType.ERROR, message);
		}
	}

}
