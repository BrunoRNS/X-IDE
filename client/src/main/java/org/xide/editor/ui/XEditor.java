package org.xide.editor.ui;

import java.awt.BorderLayout;
import java.io.IOException;
import java.nio.file.Path;

import javax.swing.BorderFactory;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JSplitPane;
import javax.swing.SwingUtilities;
import javax.swing.tree.DefaultMutableTreeNode;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.xide.editor.service.Folder;
import org.xide.ui.ThemeBorder;

import io.simpleide.api.LanguageServers;
import io.simpleide.api.SimpleEditor;
import io.simpleide.lsp.LspStatus;
import io.simpleide.ui.editor.Editor;
import io.simpleide.ui.menubar.ThemeManager;
import io.simpleide.ui.treefile.SimpleIDEFile;
import io.simpleide.ui.treefile.Tree;
import io.simpleide.ui.treefile.TreeFileFactory;
import io.simpleide.ui.treefile.Watcher;

/**
 * Exam editor coordinating the SIMPLE-IDE file tree and editor.
 *
 * @since v1.1.0
 * @author LuisOtavio13
 */
public final class XEditor extends JPanel implements AutoCloseable {

	private static final long serialVersionUID = 1L;

	private static final Logger LOGGER = LoggerFactory.getLogger(Editor.class);

	private final transient Folder folder;

	private final transient Tree tree;

	private final transient Watcher watcher;

	private final JPanel editorArea = new JPanel(new BorderLayout());

	private final JSplitPane split = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT);

	private final JLabel lspStatusLabel = new JLabel("Select a file to open.");

	private transient SimpleEditor simpleEditor;

	private Editor textEditor;

	private long editorGeneration;

	private volatile boolean closed;

	public XEditor() {
		super(new BorderLayout());
		lspStatusLabel.setOpaque(true);
		lspStatusLabel.setBorder(BorderFactory.createCompoundBorder(new ThemeBorder(1, 0, 0, 0),
				BorderFactory.createEmptyBorder(4, 8, 4, 8)));

		Folder createdFolder = null;
		Tree createdTree;
		Watcher createdWatcher = null;
		try {
			createdFolder = new Folder();
			createdTree = TreeFileFactory.createDirectory(createdFolder.getWorkspace());
			createdTree.addTreeSelectionListener(event -> openSelectedFile());
			try {
				createdWatcher = new Watcher(createdTree);
				createdWatcher.start(createdFolder.getWorkspace()).whenComplete((ignored, error) -> {
					if (error != null && !closed) {
						LOGGER.error("Could not watch the temporary workspace", error);
					}
				});
			}
			catch (IOException error) {
				LOGGER.warn("Workspace file watching is unavailable", error);
			}
		}
		catch (IOException e) {
			LOGGER.error("Could not initialize the temporary workspace", e);
			if (createdFolder != null) {
				createdFolder.close();
			}
			folder = null;
			tree = null;
			watcher = null;
			add(new JLabel("The temporary workspace could not be initialized."), BorderLayout.CENTER);
			return;
		}
		folder = createdFolder;
		tree = createdTree;
		watcher = createdWatcher;

		split.setLeftComponent(new JScrollPane(tree));
		split.setRightComponent(editorArea);
		split.setResizeWeight(0.0);
		split.setContinuousLayout(true);
		split.setDividerLocation(250);
		split.setBorder(null);
		add(split, BorderLayout.CENTER);
	}

	private void openSelectedFile() {
		Object selected = tree.getLastSelectedPathComponent();
		if (!(selected instanceof DefaultMutableTreeNode node)
				|| !(node.getUserObject() instanceof SimpleIDEFile file)) {
			return;
		}
		openFile(file.getPath());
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
		lspStatusLabel.setText("Select a file to open.");
	}

	@Override
	public void close() {
		if (closed) {
			return;
		}
		closed = true;
		closeCurrentEditor();
		if (watcher != null) {
			watcher.close();
		}
		if (folder != null) {
			folder.close();
		}
	}

}
