package org.xide.editor.ui.explorer;

import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.GraphicsEnvironment;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import java.util.function.Consumer;
import java.util.stream.Stream;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.DropMode;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JMenu;
import javax.swing.JMenuItem;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.JScrollPane;
import javax.swing.JTree;
import javax.swing.tree.DefaultMutableTreeNode;
import javax.swing.tree.DefaultTreeModel;
import javax.swing.tree.TreePath;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.xide.editor.dto.AllowedLanguageDTO;
import org.xide.editor.service.AllowedLanguagesService;
import org.xide.editor.service.WorkspaceFileSupport;
import org.xide.editor.service.workspace.WorkspaceFileOperations;

import io.simpleide.ui.ThemePalette;
import io.simpleide.ui.menubar.ThemeManager;

/**
 * Competition-aware file tree and its contextual workspace actions.
 *
 * @since v1.1.0
 * @author BrunoRNS
 */
public final class WorkspaceExplorer extends JPanel implements AutoCloseable {

	private static final long serialVersionUID = 1L;

	private static final Logger LOGGER = LoggerFactory.getLogger(WorkspaceExplorer.class);

	private static final int TREE_WIDTH = 250;

	private final transient Path workspace;

	private final transient Consumer<Path> openFile;

	private final transient WorkspaceMoveHandler moveHandler;

	private final JLabel workspaceLabel = new JLabel("My Workspace");

	private final JButton newFileButton = new JButton("New File");

	private final JButton newFolderButton = new JButton("New Folder");

	private final JTree tree;

	private final DefaultTreeModel treeModel;

	private transient Path clipboardPath;

	private boolean clipboardMove;

	public WorkspaceExplorer(Path workspace, Consumer<Path> openFile, WorkspaceMoveHandler moveHandler)
			throws IOException {
		super(new BorderLayout());
		this.workspace = workspace.toAbsolutePath().normalize();
		this.openFile = openFile;
		this.moveHandler = moveHandler;

		DefaultMutableTreeNode root = createDirectoryNode(this.workspace, "My Workspace");
		treeModel = new DefaultTreeModel(root);
		tree = new JTree(treeModel);
		tree.setRootVisible(true);
		tree.setShowsRootHandles(true);
		tree.setCellRenderer(new WorkspaceTreeCellRenderer());
		tree.addTreeSelectionListener(event -> openSelectedFile());
		tree.setTransferHandler(new WorkspaceTransferHandler(this));
		tree.setDropMode(DropMode.ON);
		if (!GraphicsEnvironment.isHeadless()) {
			tree.setDragEnabled(true);
		}
		installContextMenu();

		add(buildExplorer(), BorderLayout.CENTER);
		tree.expandRow(0);
	}

	private JPanel buildExplorer() {
		JPanel explorer = new JPanel(new BorderLayout());
		explorer.setMinimumSize(new Dimension(TREE_WIDTH, 0));
		explorer.setPreferredSize(new Dimension(TREE_WIDTH, 400));

		JPanel toolbar = new JPanel();
		toolbar.setLayout(new BoxLayout(toolbar, BoxLayout.Y_AXIS));
		toolbar.setBorder(BorderFactory.createEmptyBorder(8, 10, 8, 10));
		workspaceLabel.setFont(workspaceLabel.getFont().deriveFont(java.awt.Font.BOLD, 16f));
		workspaceLabel.setForeground(ThemePalette.of(ThemeManager.getInstance().getCurrentTheme()).accent());
		workspaceLabel.setBorder(BorderFactory.createEmptyBorder(0, 2, 0, 0));
		workspaceLabel.setAlignmentX(LEFT_ALIGNMENT);
		newFileButton.setFocusable(false);
		newFileButton.setToolTipText("Create a source file in a language allowed by the competition");
		newFileButton.addActionListener(event -> showNewFileMenu());
		newFolderButton.setFocusable(false);
		newFolderButton.setToolTipText("Create a folder in My Workspace");
		newFolderButton.addActionListener(event -> createFolder());

		JPanel actions = new JPanel(new java.awt.GridLayout(1, 2, 6, 0));
		actions.setOpaque(false);
		actions.setAlignmentX(LEFT_ALIGNMENT);
		actions.add(newFileButton);
		actions.add(newFolderButton);
		toolbar.add(workspaceLabel);
		toolbar.add(Box.createVerticalStrut(8));
		toolbar.add(actions);
		explorer.add(toolbar, BorderLayout.NORTH);
		explorer.add(new JScrollPane(tree), BorderLayout.CENTER);
		return explorer;
	}

	private void showNewFileMenu() {
		List<AllowedLanguageDTO> languages = allowedLanguages();
		if (languages.isEmpty()) {
			showError("The server has not provided any language allowed by the active competition yet.");
			return;
		}
		JPopupMenu menu = new JPopupMenu();
		for (AllowedLanguageDTO language : languages) {
			JMenuItem item = new JMenuItem(language.displayName());
			item.addActionListener(event -> createSourceFile(language));
			menu.add(item);
		}
		menu.show(newFileButton, 0, newFileButton.getHeight());
	}

	private void createSourceFile(AllowedLanguageDTO language) {
		String requestedName = JOptionPane.showInputDialog(this,
				"Enter a file name for " + language.displayName() + " (the extension is added automatically):",
				"New File", JOptionPane.PLAIN_MESSAGE);
		if (requestedName == null) {
			return;
		}
		try {
			Path createdFile = WorkspaceFileOperations.createSourceFile(selectedDirectory(), requestedName, language,
					allowedLanguages());
			refreshWorkspace(createdFile);
		}
		catch (IOException | IllegalArgumentException e) {
			showError(e.getMessage());
		}
	}

	private void createFolder() {
		String requestedName = JOptionPane.showInputDialog(this, "Enter a folder name:", "New Folder",
				JOptionPane.PLAIN_MESSAGE);
		if (requestedName == null) {
			return;
		}
		try {
			Path createdFolder = WorkspaceFileOperations.createFolder(selectedDirectory(), requestedName);
			refreshWorkspace(createdFolder);
		}
		catch (IOException | IllegalArgumentException e) {
			showError(e.getMessage());
		}
	}

	private void installContextMenu() {
		tree.addMouseListener(new java.awt.event.MouseAdapter() {
			@Override
			public void mousePressed(java.awt.event.MouseEvent event) {
				showPopup(event);
			}

			@Override
			public void mouseReleased(java.awt.event.MouseEvent event) {
				showPopup(event);
			}

			private void showPopup(java.awt.event.MouseEvent event) {
				if (!event.isPopupTrigger()) {
					return;
				}
				TreePath path = tree.getPathForLocation(event.getX(), event.getY());
				if (path == null) {
					tree.clearSelection();
				}
				else {
					tree.setSelectionPath(path);
				}

				JPopupMenu menu = new JPopupMenu();
				JMenu newFile = new JMenu("New File");
				for (AllowedLanguageDTO language : allowedLanguages()) {
					JMenuItem item = new JMenuItem(language.displayName());
					item.addActionListener(action -> createSourceFile(language));
					newFile.add(item);
				}
				if (newFile.getItemCount() == 0) {
					JMenuItem waiting = new JMenuItem("No allowed languages yet");
					waiting.setEnabled(false);
					newFile.add(waiting);
				}
				menu.add(newFile);
				JMenuItem newFolder = new JMenuItem("New Folder");
				newFolder.addActionListener(action -> createFolder());
				menu.add(newFolder);
				menu.addSeparator();

				boolean canEdit = selectedEntry() != null && !selectedEntry().path().equals(workspace);
				addContextAction(menu, "Cut", canEdit, action -> copySelection(true));
				addContextAction(menu, "Copy", canEdit, action -> copySelection(false));
				addContextAction(menu, "Paste", clipboardPath != null, action -> pasteSelection());
				menu.addSeparator();
				addContextAction(menu, "Rename", canEdit, action -> renameSelected());
				addContextAction(menu, "Delete", canEdit, action -> deleteSelected());
				menu.show(tree, event.getX(), event.getY());
			}
		});
	}

	private static void addContextAction(JPopupMenu menu, String label, boolean enabled,
			java.awt.event.ActionListener action) {
		JMenuItem item = new JMenuItem(label);
		item.setEnabled(enabled);
		item.addActionListener(action);
		menu.add(item);
	}

	private void copySelection(boolean move) {
		WorkspaceEntry entry = selectedEntry();
		if (entry == null || entry.path().equals(workspace)) {
			return;
		}
		if (!validWorkspaceItem(entry.path())) {
			showError("Only competition-supported source files and their folders can be copied.");
			return;
		}
		clipboardPath = entry.path();
		clipboardMove = move;
	}

	private void pasteSelection() {
		if (clipboardPath == null || !Files.exists(clipboardPath)) {
			return;
		}
		try {
			Path source = clipboardPath;
			Path target = selectedDirectory().resolve(source.getFileName());
			if (Files.exists(target) || (Files.isDirectory(source) && target.startsWith(source))) {
				throw new IOException("The destination already contains this item or is inside it.");
			}
			Path activePath = clipboardMove ? moveHandler.beforeMove(source) : null;
			if (clipboardMove) {
				Files.move(source, target);
				clipboardPath = null;
			}
			else {
				WorkspaceFileOperations.copy(source, target);
			}
			refreshWorkspace(target);
			if (activePath != null) {
				moveHandler.afterMove(source, target, activePath);
			}
		}
		catch (IOException e) {
			showError(e.getMessage());
		}
	}

	private void renameSelected() {
		WorkspaceEntry entry = selectedEntry();
		if (entry == null || entry.path().equals(workspace)) {
			return;
		}
		String requestedName = JOptionPane.showInputDialog(this, "Enter a new name:", "Rename",
				JOptionPane.PLAIN_MESSAGE);
		if (requestedName == null) {
			return;
		}
		try {
			Path activePath = moveHandler.beforeMove(entry.path());
			Path target = WorkspaceFileOperations.rename(entry.path(), requestedName, entry.directory(),
					allowedLanguages());
			refreshWorkspace(target);
			if (activePath != null) {
				moveHandler.afterMove(entry.path(), target, activePath);
			}
		}
		catch (IOException | IllegalArgumentException e) {
			showError(e.getMessage());
		}
	}

	private void deleteSelected() {
		WorkspaceEntry entry = selectedEntry();
		if (entry == null || entry.path().equals(workspace)) {
			return;
		}
		int result = JOptionPane.showConfirmDialog(this, "Delete \"" + entry.name() + "\"?", "Delete",
				JOptionPane.YES_NO_OPTION, JOptionPane.WARNING_MESSAGE);
		if (result != JOptionPane.YES_OPTION) {
			return;
		}
		moveHandler.beforeDelete(entry.path());
		try {
			WorkspaceFileOperations.delete(entry.path());
			refreshWorkspace(workspace);
		}
		catch (IOException e) {
			showError(e.getMessage());
		}
	}

	private void openSelectedFile() {
		WorkspaceEntry entry = selectedEntry();
		if (entry == null || entry.directory()) {
			return;
		}
		if (!WorkspaceFileSupport.isAllowedSourceFile(entry.path().getFileName().toString(), allowedLanguages())) {
			LOGGER.warn("Ignoring workspace file not allowed by the active competition: {}", entry.path());
			return;
		}
		openFile.accept(entry.path());
	}

	private WorkspaceEntry selectedEntry() {
		TreePath selection = tree.getSelectionPath();
		if (selection != null && selection.getLastPathComponent() instanceof DefaultMutableTreeNode node
				&& node.getUserObject() instanceof WorkspaceEntry entry) {
			return entry;
		}
		return null;
	}

	private Path selectedDirectory() {
		WorkspaceEntry entry = selectedEntry();
		if (entry == null) {
			return workspace;
		}
		return entry.directory() ? entry.path() : entry.path().getParent();
	}

	private void refreshWorkspace(Path selectPath) throws IOException {
		DefaultMutableTreeNode root = createDirectoryNode(workspace, "My Workspace");
		treeModel.setRoot(root);
		tree.expandRow(0);
		DefaultMutableTreeNode selected = findNode(root, selectPath);
		if (selected != null) {
			TreePath path = new TreePath(selected.getPath());
			tree.expandPath(path.getParentPath());
			tree.setSelectionPath(path);
			tree.scrollPathToVisible(path);
		}
	}

	private DefaultMutableTreeNode createDirectoryNode(Path path, String displayName) throws IOException {
		DefaultMutableTreeNode node = new DefaultMutableTreeNode(new WorkspaceEntry(path, displayName, true));
		try (Stream<Path> children = Files.list(path)) {
			for (Path child : children
				.sorted(Comparator.comparing((Path candidate) -> !Files.isDirectory(candidate))
					.thenComparing(candidate -> candidate.getFileName().toString(), String.CASE_INSENSITIVE_ORDER))
				.toList()) {
				if (Files.isDirectory(child)) {
					node.add(createDirectoryNode(child, child.getFileName().toString()));
				}
				else if (WorkspaceFileSupport.isAllowedSourceFile(child.getFileName().toString(), allowedLanguages())) {
					node.add(new DefaultMutableTreeNode(
							new WorkspaceEntry(child, child.getFileName().toString(), false)));
				}
			}
		}
		return node;
	}

	private static DefaultMutableTreeNode findNode(DefaultMutableTreeNode node, Path target) {
		if (node.getUserObject() instanceof WorkspaceEntry entry && entry.path().equals(target)) {
			return node;
		}
		for (int index = 0; index < node.getChildCount(); index++) {
			DefaultMutableTreeNode found = findNode((DefaultMutableTreeNode) node.getChildAt(index), target);
			if (found != null) {
				return found;
			}
		}
		return null;
	}

	private void showError(String message) {
		JOptionPane.showMessageDialog(this, message, "Workspace", JOptionPane.ERROR_MESSAGE);
	}

	Path workspace() {
		return workspace;
	}

	List<AllowedLanguageDTO> allowedLanguages() {
		return AllowedLanguagesService.getAllowedLanguages();
	}

	boolean validWorkspaceItem(Path path) {
		return WorkspaceFileOperations.isAllowedWorkspaceItem(path, workspace, allowedLanguages());
	}

	void refreshAfterDrop(Path path) throws IOException {
		refreshWorkspace(path);
	}

	WorkspaceMoveHandler moveHandler() {
		return moveHandler;
	}

	WorkspaceEntry selectedEntryForTransfer() {
		return selectedEntry();
	}

	void showTransferError(String message) {
		showError(message);
	}

	@Override
	public void close() {
		newFileButton.setEnabled(false);
		clipboardPath = null;
	}

}
