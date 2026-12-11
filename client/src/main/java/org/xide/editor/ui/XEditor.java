package org.xide.editor.ui;

import java.awt.BorderLayout;
import java.awt.Dimension;
import java.io.IOException;
import java.nio.file.Path;

import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JSplitPane;
import javax.swing.SwingUtilities;
import javax.swing.tree.DefaultMutableTreeNode;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.xide.editor.service.EditorSource;
import org.xide.editor.service.Folder;
import org.xide.editor.service.WebSocketEditorTransport;
import org.xide.problem.dto.ProblemDTO;

import io.simpleide.api.Debugger;
import io.simpleide.language.io.OutputType;
import io.simpleide.ui.io.IOPanel;
import io.simpleide.ui.treefile.SimpleIDEFile;
import io.simpleide.ui.treefile.Tree;
import io.simpleide.ui.treefile.TreeFileFactory;

/**
 * Exam editor composing the SIMPLE-IDE file tree, source editor, whole-program console
 * and execution actions.
 *
 * <p>
 * The console is configured for whole-program input: Test and Debug send the complete
 * text at once, while Submit sends the selected problem and the current source.
 *
 * <p>
 * Old Editor class was renamed to XEditor to avoid confusion with the SimpleIDE Editor
 * class.
 *
 * @since v1.1.0
 * @author LuisOtavio13
 * @author BrunoRNS
 */
public final class XEditor extends JPanel implements AutoCloseable {

	private static final long serialVersionUID = 1L;

	private static final Logger LOGGER = LoggerFactory.getLogger(XEditor.class);

	private final transient Folder folder;

	private final transient Tree tree;

	private final SourceEditorPane sourceEditor;

	private final transient EditorConsole console = new EditorConsole();

	private final IOPanel ioPanel = console.panel();

	private final transient EditorActionBar actionBar;

	private final transient ExecutionController executionController;

	private final transient DebugSessionController debugController;

	private volatile boolean closed;

	public XEditor() {
		super(new BorderLayout());
		debugController = new DebugSessionController(new WebSocketEditorTransport(), ioPanel, this::updateActionStates);
		executionController = new ExecutionController(new WebSocketEditorTransport(), ioPanel,
				() -> debugController.isActive() || ioPanel.isExecutionActive() || closed, this::updateActionStates);
		actionBar = new EditorActionBar(this::runTest, this::startDebug, this::submit, this::updateActionStates);
		add(actionBar, BorderLayout.NORTH);
		ioPanel.setPreferredSize(new Dimension(600, 190));
		ioPanel.setMinimumSize(new Dimension(240, 110));

		Folder createdFolder = null;
		Tree createdTree;
		try {
			createdFolder = new Folder();
			createdTree = TreeFileFactory.createDirectory(createdFolder.getWorkspace());
			createdTree.addTreeSelectionListener(event -> openSelectedFile());
		}
		catch (IOException e) {
			LOGGER.error("Could not initialize the temporary workspace", e);
			if (createdFolder != null) {
				createdFolder.close();
			}
			folder = null;
			tree = null;
			sourceEditor = new SourceEditorPane();
			add(new JLabel("The temporary workspace could not be initialized."), BorderLayout.CENTER);
			updateActionStates();
			return;
		}
		folder = createdFolder;
		tree = createdTree;
		sourceEditor = new SourceEditorPane(tree::createNewFile, tree::createNewDirectory,
				() -> appendError("Opening another workspace is unavailable during an exam."));
		sourceEditor.addSelectedTabListener(ignored -> updateActionStates());

		JSplitPane split = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT);
		split.setLeftComponent(new JScrollPane(tree));
		split.setRightComponent(sourceEditor);
		split.setResizeWeight(0.0);
		split.setContinuousLayout(true);
		split.setDividerLocation(250);
		split.setBorder(null);
		JSplitPane workspace = new JSplitPane(JSplitPane.VERTICAL_SPLIT, split, ioPanel);
		workspace.setResizeWeight(0.72);
		workspace.setContinuousLayout(true);
		workspace.setBorder(null);
		add(workspace, BorderLayout.CENTER);
		SwingUtilities.invokeLater(() -> workspace.setDividerLocation(0.72));
		updateActionStates();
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
			if (ioPanel.isExecutionActive()) {
				ioPanel.finishExecution();
			}
			if (debugController.isActive()) {
				debugController.stop();
			}
			sourceEditor.open(path);
			updateActionStates();
		}
		catch (IOException e) {
			LOGGER.error("Error opening file: " + path, e);
			appendError("Could not open " + path.getFileName() + ": " + EditorErrors.message(e));
			updateActionStates();
		}
	}

	private void runTest() {
		try {
			EditorSource source = sourceEditor.currentSource();
			executionController.execute(new TestExecutionAction(), source, console.inputText());
		}
		catch (IllegalArgumentException | IllegalStateException error) {
			appendError(error.getMessage());
		}
	}

	private void submit() {
		ProblemDTO problem = actionBar.selectedProblem();
		if (problem == null) {
			appendError("Select a problem before submitting.");
			return;
		}
		try {
			EditorSource source = sourceEditor.currentSource();
			executionController.execute(new SubmitExecutionAction(problem), source, console.inputText());
		}
		catch (IllegalArgumentException | IllegalStateException error) {
			appendError(error.getMessage());
		}
	}

	private void startDebug() {
		final EditorSource source;
		try {
			source = sourceEditor.currentSource();
			if (!Debugger.isSupported(source.path())) {
				throw new IllegalArgumentException("SIMPLE-IDE does not support debugging this file type.");
			}
			sourceEditor.save();
		}
		catch (IOException | IllegalArgumentException | IllegalStateException error) {
			appendError(error.getMessage());
			return;
		}
		if (executionController.isBusy() || ioPanel.isExecutionActive() || debugController.isActive() || closed) {
			return;
		}
		debugController.start(source, sourceEditor.breakpoints(), console.inputText());
	}

	private void updateActionStates() {
		boolean sourceAvailable = sourceEditor.hasEditableSource() && !closed;
		boolean busy = executionController.isBusy() || ioPanel.isExecutionActive() || debugController.isActive()
				|| closed;
		ProblemDTO selectedProblem = actionBar.selectedProblem();
		actionBar.setActionStates(sourceAvailable && !busy, sourceAvailable && !busy && sourceEditor.canDebug(),
				sourceAvailable && !busy && selectedProblem != null);
	}

	private void appendError(String message) {
		if (message != null && !message.isBlank()) {
			ioPanel.appendLine(OutputType.ERROR, message);
		}
	}

	@Override
	@SuppressWarnings("ConvertToTryWithResources")
	public void close() {
		if (closed) {
			return;
		}
		debugController.close();
		closed = true;
		executionController.close();
		ioPanel.finishExecution();
		sourceEditor.closeEditor();
		actionBar.close();
		if (folder != null) {
			folder.close();
		}
	}

}
