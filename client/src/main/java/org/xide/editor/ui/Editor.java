package org.xide.editor.ui;

import java.awt.BorderLayout;
import java.awt.Dimension;
import java.io.IOException;

import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JSplitPane;
import javax.swing.tree.DefaultMutableTreeNode;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.xide.editor.service.Folder;

import io.simpleide.api.SimpleEditor;
import io.simpleide.ui.menubar.ThemeManager;
import io.simpleide.ui.treefile.Directory;
import io.simpleide.ui.treefile.Tree;
import io.simpleide.ui.treefile.TreeFile;
import io.simpleide.ui.treefile.TreeFileFactory;

/**
 * Editor panel of the exam environment: a file tree of a temporary folder on the left and
 * the SIMPLE-IDE editor of the selected file on the right.
 *
 * <p>
 * Selecting a file in the tree opens it in the editor area, replacing the previously open
 * file and keeping its text area registered with the {@link ThemeManager} so theme
 * changes reach the current file.
 *
 * @since v1.1.0
 * @author LuisOtavio13
 */
public final class Editor extends JPanel {

	private static final long serialVersionUID = 1L;

	private static final Logger LOGGER = LoggerFactory.getLogger(Editor.class);

	private static final int TREE_WIDTH = 220;

	private volatile Folder folder;

	private Tree tree;

	private SimpleEditor simpleEditor;

	private io.simpleide.ui.editor.Editor textEditor;

	private final JPanel editorArea = new JPanel(new BorderLayout());

	private final JSplitPane split = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT);

	public Editor() {
		super(new BorderLayout());

		folder = new Folder();

		try {
			tree = TreeFileFactory.createDirectory(folder.getTempFolder());

			JScrollPane treeScroll = new JScrollPane(tree);
			treeScroll.setMinimumSize(new Dimension(180, 0));
			treeScroll.setPreferredSize(new Dimension(TREE_WIDTH, 400));

			split.setLeftComponent(treeScroll);
			split.setRightComponent(editorArea);
			split.setResizeWeight(0.0);
			split.setContinuousLayout(true);
			split.setDividerLocation(TREE_WIDTH);
			split.setBorder(null);

			add(split, BorderLayout.CENTER);

			configureShowEditor();
		}
		catch (IOException e) {
			LOGGER.error("Error creating tree for temp folder", e);
		}
	}

	private void openFile(TreeFile file) {
		try {
			if (simpleEditor != null) {
				editorArea.remove(simpleEditor.component());
				unregisterTheme();
				simpleEditor.close();
			}

			simpleEditor = SimpleEditor.open(file.getPath());
			registerTheme();

			editorArea.add(simpleEditor.component(), BorderLayout.CENTER);

			editorArea.revalidate();
			editorArea.repaint();

			simpleEditor.startLanguageServer().thenAccept(client -> {
				LOGGER.info("LSP conectado: {}", client);
			}).exceptionally(error -> {
				LOGGER.error("Falha ao iniciar LSP", error);
				return null;
			});
		}
		catch (Exception e) {
			LOGGER.error("Error opening file: " + file.getPath(), e);
		}
	}

	/**
	 * Keeps the text area of the current file in the {@link ThemeManager} list, so every
	 * theme change is applied to it as well. Media, large-text and binary viewers have no
	 * text area and keep their own rendering.
	 */
	private void registerTheme() {
		try {
			textEditor = simpleEditor.textArea();
			ThemeManager.getInstance().register(textEditor);
		}
		catch (IllegalStateException e) {
			LOGGER.debug("File has no text area; theme not applied.");
		}
	}

	private void unregisterTheme() {
		if (textEditor != null) {
			ThemeManager.getInstance().unregister(textEditor);
			textEditor = null;
		}
	}

	private void configureShowEditor() {
		tree.addTreeSelectionListener(e -> {
			Object object = tree.getLastSelectedPathComponent();
			if (object instanceof DefaultMutableTreeNode node && node.getUserObject() instanceof TreeFile file
					&& !(file instanceof Directory)) {
				openFile(file);
			}
		});
	}

}
