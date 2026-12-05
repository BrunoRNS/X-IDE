package org.xide.editor.ui;

import java.awt.BorderLayout;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import javax.swing.BorderFactory;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JSplitPane;
import javax.swing.SwingUtilities;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.xide.editor.service.Folder;
import org.xide.editor.ui.explorer.WorkspaceExplorer;
import org.xide.editor.ui.explorer.WorkspaceMoveHandler;
import org.xide.ui.ThemeBorder;

import io.simpleide.api.LanguageServers;
import io.simpleide.api.SimpleEditor;
import io.simpleide.lsp.LspStatus;
import io.simpleide.ui.menubar.ThemeManager;

/**
 * Exam editor coordinating the workspace explorer and SIMPLE-IDE editor.
 *
 * @since v1.1.0
 * @author LuisOtavio13
 */
public final class Editor extends JPanel implements AutoCloseable, WorkspaceMoveHandler {

	private static final long serialVersionUID = 1L;

	private static final Logger LOGGER = LoggerFactory.getLogger(Editor.class);

	private final transient Folder folder;

	private final transient WorkspaceExplorer workspaceExplorer;

	private final JPanel editorArea = new JPanel(new BorderLayout());

	private final JSplitPane split = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT);

	private final JLabel lspStatusLabel = new JLabel("Select a source file to start editing.");

	private transient SimpleEditor simpleEditor;

	private io.simpleide.ui.editor.Editor textEditor;

	private long editorGeneration;

	private boolean closed;

	public Editor() {
		super(new BorderLayout());
		lspStatusLabel.setOpaque(true);
		lspStatusLabel.setBorder(BorderFactory.createCompoundBorder(new ThemeBorder(1, 0, 0, 0),
				BorderFactory.createEmptyBorder(4, 8, 4, 8)));

		Folder createdFolder = null;
		WorkspaceExplorer createdExplorer;
		try {
			createdFolder = new Folder();
			createdExplorer = new WorkspaceExplorer(createdFolder.getTempFolder(), this::openFile, this);
		}
		catch (IOException e) {
			LOGGER.error("Could not initialize the temporary workspace", e);
			if (createdFolder != null) {
				createdFolder.close();
			}
			folder = null;
			workspaceExplorer = null;
			add(new JLabel("The temporary workspace could not be initialized."), BorderLayout.CENTER);
			return;
		}
		folder = createdFolder;
		workspaceExplorer = createdExplorer;

		split.setLeftComponent(workspaceExplorer);
		split.setRightComponent(editorArea);
		split.setResizeWeight(0.0);
		split.setContinuousLayout(true);
		split.setDividerLocation(250);
		split.setBorder(null);
		add(split, BorderLayout.CENTER);
	}

	private void openFile(Path path) {
		try {
			closeCurrentEditor();
			long generation = ++editorGeneration;
			lspStatusLabel.setText(LanguageServers.isSupported(path) ? "LSP: checking availability..."
					: "LSP: unavailable for this language or platform");
			simpleEditor = SimpleEditor.open(path, status -> updateLanguageServerStatus(generation, status));
			registerTheme();
			editorArea.add(simpleEditor.component(), BorderLayout.CENTER);
			editorArea.add(lspStatusLabel, BorderLayout.SOUTH);
			editorArea.revalidate();
			editorArea.repaint();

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
				LOGGER.info(
						"No language server is available for {} on this platform; local syntax support remains active",
						path);
			}
		}
		catch (IOException e) {
			LOGGER.error("Error opening file: " + path, e);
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

	private void registerTheme() {
		try {
			textEditor = simpleEditor.textArea();
			ThemeManager.getInstance().register(textEditor);
		}
		catch (IllegalStateException e) {
			LOGGER.debug("File has no editable text area; editor theme not registered.");
		}
	}

	private void closeCurrentEditor() {
		if (simpleEditor == null) {
			return;
		}
		editorGeneration++;
		editorArea.remove(simpleEditor.component());
		if (textEditor != null) {
			ThemeManager.getInstance().unregister(textEditor);
			textEditor = null;
		}
		simpleEditor.close();
		simpleEditor = null;
		lspStatusLabel.setText("Select a source file to start editing.");
	}

	private Path activeEditorPathWithin(Path source) {
		if (simpleEditor == null) {
			return null;
		}
		Path openPath = simpleEditor.path();
		return openPath.equals(source) || (Files.isDirectory(source) && openPath.startsWith(source)) ? openPath : null;
	}

	@Override
	public Path beforeMove(Path source) throws IOException {
		Path openPath = activeEditorPathWithin(source);
		if (openPath != null) {
			simpleEditor.save();
		}
		return openPath;
	}

	@Override
	public void afterMove(Path source, Path target, Path openPath) {
		if (openPath != null) {
			openFile(target.resolve(source.relativize(openPath)));
		}
	}

	@Override
	public void beforeDelete(Path path) {
		if (activeEditorPathWithin(path) != null) {
			closeCurrentEditor();
		}
	}

	@Override
	public void close() {
		if (closed) {
			return;
		}
		closed = true;
		closeCurrentEditor();
		if (workspaceExplorer != null) {
			workspaceExplorer.close();
		}
		if (folder != null) {
			folder.close();
		}
	}

}
