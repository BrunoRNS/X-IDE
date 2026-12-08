package org.xide.editor.ui;

import java.awt.BorderLayout;
import java.io.IOException;
import java.nio.file.Path;
import java.util.List;

import javax.swing.BorderFactory;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.SwingUtilities;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.xide.editor.service.EditorSource;
import org.xide.ui.ThemeBorder;

import io.simpleide.api.Debugger;
import io.simpleide.api.LanguageServers;
import io.simpleide.api.SimpleEditor;
import io.simpleide.lsp.LspStatus;
import io.simpleide.ui.editor.Editor;
import io.simpleide.ui.menubar.ThemeManager;

/**
 * Hosts the SIMPLE-IDE editor for the currently open file and owns its language server
 * status.
 *
 * @since v1.1.0
 * @author BrunoRNS
 * @see XEditor
 */
public final class SourceEditorPane extends JPanel {

	private static final long serialVersionUID = 1L;

	private static final Logger LOGGER = LoggerFactory.getLogger(SourceEditorPane.class);

	private final JLabel lspStatusLabel = new JLabel("Select a file to open.");

	private transient SimpleEditor simpleEditor;

	private Editor textEditor;

	private long editorGeneration;

	public SourceEditorPane() {
		super(new BorderLayout());
		lspStatusLabel.setOpaque(true);
		lspStatusLabel.setBorder(BorderFactory.createCompoundBorder(new ThemeBorder(1, 0, 0, 0),
				BorderFactory.createEmptyBorder(4, 8, 4, 8)));
		add(lspStatusLabel, BorderLayout.SOUTH);
	}

	/**
	 * Opens a file, replacing the current editor and starting its language server when
	 * available.
	 * @param path file to open
	 * @throws IOException when SIMPLE-IDE cannot open the file
	 */
	public void open(Path path) throws IOException {
		closeEditor();
		long generation = ++editorGeneration;
		lspStatusLabel.setText(LanguageServers.isSupported(path) ? "LSP: checking availability..."
				: "LSP: unavailable for this language or platform");
		simpleEditor = SimpleEditor.open(path, status -> updateLanguageServerStatus(generation, status));
		registerTheme();
		add(simpleEditor.component(), BorderLayout.CENTER);
		revalidate();
		repaint();

		if (LanguageServers.isSupported(path)) {
			simpleEditor.startLanguageServer().exceptionally(error -> {
				LOGGER.error("Could not start the local language server for {}", path, error);
				SwingUtilities.invokeLater(() -> {
					if (generation == editorGeneration) {
						lspStatusLabel.setText("LSP: failed to start");
					}
				});
				return null;
			});
		}
		else {
			LOGGER.info("No language server is available for {} on this platform; local syntax support remains active",
					path);
		}
	}

	/** Closes the current editor and unregisters its theme. */
	public void closeEditor() {
		if (simpleEditor == null) {
			return;
		}
		editorGeneration++;
		remove(simpleEditor.component());
		if (textEditor != null) {
			ThemeManager.getInstance().unregister(textEditor);
			textEditor = null;
		}
		simpleEditor.close();
		simpleEditor = null;
		lspStatusLabel.setText("Select a file to open.");
		revalidate();
		repaint();
	}

	/**
	 * Whether an editable source is currently registered with the theme manager.
	 * @return {@code true} when the open file exposes editable text
	 */
	public boolean hasEditableSource() {
		return textEditor != null;
	}

	/**
	 * Takes a snapshot of the open file.
	 * @return the current file path and contents
	 * @throws IllegalStateException when no file is open or it has no editable text
	 */
	public EditorSource currentSource() {
		if (simpleEditor == null) {
			throw new IllegalStateException("Open a source file in the SIMPLE-IDE editor first.");
		}
		try {
			return new EditorSource(simpleEditor.path(), simpleEditor.textArea().getText());
		}
		catch (IllegalStateException error) {
			throw new IllegalStateException("The selected file does not have an editable source area.", error);
		}
	}

	/**
	 * Saves the open file through SIMPLE-IDE.
	 * @throws IOException when the file cannot be written
	 */
	public void save() throws IOException {
		if (simpleEditor != null) {
			simpleEditor.save();
		}
	}

	/**
	 * Returns the breakpoints registered in the open editor tab.
	 * @return one-based breakpoint lines
	 */
	public List<Integer> breakpoints() {
		return simpleEditor == null ? List.of() : simpleEditor.tab().getBreakpoints();
	}

	/**
	 * Whether SIMPLE-IDE can debug the open file.
	 * @return {@code true} when the file type supports debugging
	 */
	public boolean canDebug() {
		return simpleEditor != null && Debugger.isSupported(simpleEditor.path());
	}

	private void registerTheme() {
		try {
			textEditor = simpleEditor.textArea();
			ThemeManager.getInstance().register(textEditor);
		}
		catch (IllegalStateException error) {
			LOGGER.debug("File has no editable text area; editor theme not registered.");
		}
	}

	private void updateLanguageServerStatus(long generation, LspStatus status) {
		LOGGER.info("LSP {}: {}", status.serverName(), status.state());
		String state = switch (status.state()) {
			case CHECKING_VERSION -> "Checking";
			case DOWNLOADING -> "Downloading";
			case EXTRACTING -> "Extracting";
			case INSTALLING -> "Installing";
			case STARTING -> "Starting";
			case RUNNING -> "Running";
			case FAILED -> "Failed";
			case IDLE -> "Idle";
		};
		SwingUtilities.invokeLater(() -> {
			if (generation == editorGeneration) {
				lspStatusLabel.setText("LSP: " + status.serverName() + " - " + state);
			}
		});
	}

}
