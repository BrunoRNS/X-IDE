package org.xide.editor.ui;

import java.awt.BorderLayout;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;

import javax.swing.BorderFactory;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTabbedPane;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import javax.swing.event.ChangeListener;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.xide.editor.service.EditorSource;
import org.xide.ui.ThemeBorder;

import io.simpleide.api.Debugger;
import io.simpleide.api.LanguageServers;
import io.simpleide.lsp.LspStatus;
import io.simpleide.ui.editor.Editor;
import io.simpleide.ui.editor.EditorManager;
import io.simpleide.ui.editor.EditorTab;
import io.simpleide.ui.treefile.SimpleIDEFile;

/**
 * Hosts the SIMPLE-IDE editor manager and its tabs, and exposes the selected source to
 * the exam editor.
 *
 * @since v1.1.0
 * @author BrunoRNS
 * @see XEditor
 */
public final class SourceEditorPane extends JPanel {

	private static final long serialVersionUID = 1L;

	private static final Logger LOGGER = LoggerFactory.getLogger(SourceEditorPane.class);

	private static final List<SourceEditorPane> activePanes = new CopyOnWriteArrayList<>();

	private static volatile LspStatus latestLanguageServerStatus;

	private final JLabel lspStatusLabel = new JLabel("Select a file to open.");

	private final EditorManager editorManager;

	private final List<Consumer<EditorTab>> selectedTabListeners = new ArrayList<>();

	private final ChangeListener tabSelectionListener;

	private final Timer tabLoadMonitor = new Timer(100, event -> notifyWhenSelectedTabIsReady());

	private final Runnable createFile;

	private final Runnable openFolder;

	private long editorGeneration;

	public SourceEditorPane() {
		this(() -> {
		}, () -> {
		}, () -> {
		});
	}

	/**
	 * Creates the editor manager with the workspace actions shown on its welcome tab.
	 * @param createFile action for creating a workspace file
	 * @param createFolder action for creating a workspace folder
	 * @param openFolder action for selecting a workspace
	 */
	public SourceEditorPane(Runnable createFile, Runnable createFolder, Runnable openFolder) {
		super(new BorderLayout());
		Objects.requireNonNull(createFile, "createFile");
		Objects.requireNonNull(createFolder, "createFolder");
		Objects.requireNonNull(openFolder, "openFolder");
		this.createFile = createFile;
		this.openFolder = openFolder;
		EditorManager manager = EditorManager.getInstance();
		if (manager == null) {
			new EditorManager(createFile, createFolder, openFolder, SourceEditorPane::publishLanguageServerStatus);
			manager = EditorManager.getInstance();
		}
		if (manager == null) {
			throw new IllegalStateException("SIMPLE-IDE editor manager was not initialized.");
		}
		editorManager = manager;
		activePanes.add(this);
		JTabbedPane tabs = manager.getJTabbedPane();
		tabLoadMonitor.setRepeats(false);
		tabSelectionListener = event -> {
			installWelcomeScreen(tabs);
			notifySelectedTabListeners();
			tabLoadMonitor.restart();
		};
		tabs.addChangeListener(tabSelectionListener);
		add(tabs, BorderLayout.CENTER);
		installWelcomeScreen(tabs);
		lspStatusLabel.setOpaque(true);
		lspStatusLabel.setBorder(BorderFactory.createCompoundBorder(new ThemeBorder(1, 0, 0, 0),
				BorderFactory.createEmptyBorder(4, 8, 4, 8)));
		add(lspStatusLabel, BorderLayout.SOUTH);
		LspStatus latestStatus = latestLanguageServerStatus;
		if (latestStatus != null) {
			updateLanguageServerStatus(latestStatus);
		}
	}

	/**
	 * Opens a file in a managed tab, selecting its existing tab when it is already open.
	 * @param path file to open
	 * @throws IOException when SIMPLE-IDE cannot open the file
	 */
	public void open(Path path) throws IOException {
		Objects.requireNonNull(path, "path");
		lspStatusLabel.setText(LanguageServers.isSupported(path) ? "LSP: checking availability..."
				: "LSP: unavailable for this language or platform");
		editorManager.openFile(SimpleIDEFile.lazy(path));
		revalidate();
		repaint();
		if (!LanguageServers.isSupported(path)) {
			LOGGER.info("No language server is available for {} on this platform; local syntax support remains active",
					path);
		}
	}

	/** Closes the managed editor tabs. */
	public void closeEditor() {
		editorGeneration++;
		activePanes.remove(this);
		tabLoadMonitor.stop();
		editorManager.closeAllEditors();
		editorManager.getJTabbedPane().removeChangeListener(tabSelectionListener);
		selectedTabListeners.clear();
		lspStatusLabel.setText("Select a file to open.");
		revalidate();
		repaint();
	}

	/**
	 * Whether the selected tab exposes editable source text.
	 * @return {@code true} when the open file exposes editable text
	 */
	public boolean hasEditableSource() {
		return editorManager.getSelectedEditor() != null;
	}

	/**
	 * Takes a snapshot of the open file.
	 * @return the current file path and contents
	 * @throws IllegalStateException when no file is open or it has no editable text
	 */
	public EditorSource currentSource() {
		EditorTab selectedTab = editorManager.getSelectedEditorTab();
		Editor textEditor = editorManager.getSelectedEditor();
		if (selectedTab == null) {
			throw new IllegalStateException("Open a source file in the SIMPLE-IDE editor first.");
		}
		if (textEditor == null) {
			throw new IllegalStateException("The selected file does not have an editable source area.");
		}
		return new EditorSource(selectedTab.getFile().getPath(), textEditor.getText());
	}

	/**
	 * Saves the open file through SIMPLE-IDE.
	 * @throws IOException when the file cannot be written
	 */
	public void save() throws IOException {
		EditorTab selectedTab = editorManager.getSelectedEditorTab();
		if (selectedTab != null) {
			selectedTab.save();
		}
	}

	/**
	 * Returns the breakpoints registered in the open editor tab.
	 * @return one-based breakpoint lines
	 */
	public List<Integer> breakpoints() {
		EditorTab selectedTab = editorManager.getSelectedEditorTab();
		return selectedTab == null ? List.of() : selectedTab.getBreakpoints();
	}

	/**
	 * Whether SIMPLE-IDE can debug the open file.
	 * @return {@code true} when the file type supports debugging
	 */
	public boolean canDebug() {
		EditorTab selectedTab = editorManager.getSelectedEditorTab();
		return selectedTab != null && selectedTab.getEditor() != null
				&& Debugger.isSupported(selectedTab.getFile().getPath());
	}

	/**
	 * Registers a callback for tab changes in the shared manager.
	 * @param listener callback invoked with the selected tab, or {@code null} for the
	 * welcome page
	 */
	public void addSelectedTabListener(Consumer<EditorTab> listener) {
		selectedTabListeners.add(Objects.requireNonNull(listener, "listener"));
	}

	private void installWelcomeScreen(JTabbedPane tabs) {
		if (tabs.getTabCount() == 1 && "Welcome".equals(tabs.getTitleAt(0))
				&& !EditorWelcomeScreen.COMPONENT_NAME.equals(tabs.getComponentAt(0).getName())) {
			tabs.setComponentAt(0, EditorWelcomeScreen.create(openFolder, createFile));
		}
	}

	private void updateLanguageServerStatus(LspStatus status) {
		long generation = editorGeneration;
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

	private static void publishLanguageServerStatus(LspStatus status) {
		latestLanguageServerStatus = status;
		LOGGER.info("LSP {}: {}", status.serverName(), status.state());
		activePanes.forEach(pane -> pane.updateLanguageServerStatus(status));
	}

	private void notifyWhenSelectedTabIsReady() {
		EditorTab selected = editorManager.getSelectedEditorTab();
		if (selected != null && selected.isLoading()) {
			tabLoadMonitor.restart();
			return;
		}
		notifySelectedTabListeners();
	}

	private void notifySelectedTabListeners() {
		EditorTab selected = editorManager.getSelectedEditorTab();
		for (Consumer<EditorTab> listener : List.copyOf(selectedTabListeners)) {
			listener.accept(selected);
		}
	}

}
