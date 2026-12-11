package org.xide.editor.ui;

import java.awt.Component;
import java.awt.Container;
import java.nio.file.Files;
import java.nio.file.Path;

import javax.swing.JLabel;
import javax.swing.JScrollPane;
import javax.swing.JSplitPane;
import javax.swing.tree.DefaultMutableTreeNode;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertNotNull;

import org.assertj.swing.edt.GuiActionRunner;
import org.junit.jupiter.api.Test;

import io.simpleide.ui.treefile.Directory;
import io.simpleide.ui.treefile.Tree;
import io.simpleide.ui.treefile.TreeFileCellRenderer;

/**
 * Verifies the editor delegates workspace navigation and file operations to SIMPLE-IDE.
 *
 * @since v1.1.0
 * @author BrunoRNS
 */
class EditorSimpleIdeTreeTest {

	@Test
	void usesTheSimpleIdeTreeAndASingleTemporaryWorkspaceRoot() {
		XEditor editor = GuiActionRunner.execute(XEditor::new);
		Path workspacePath;
		Path temporaryFolder;
		try {
			assertNotNull(editor);
			JSplitPane workspace = findComponent(editor, JSplitPane.class);
			assertNotNull(workspace);
			JSplitPane split = (JSplitPane) workspace.getTopComponent();
			JScrollPane treeScroll = (JScrollPane) split.getLeftComponent();
			Tree tree = (Tree) treeScroll.getViewport().getView();
			assertThat(tree.getTransferHandler()).isNotNull();
			assertThat(tree.getCellRenderer()).isInstanceOf(TreeFileCellRenderer.class);

			DefaultMutableTreeNode rootNode = (DefaultMutableTreeNode) tree.getModel().getRoot();
			assertThat(rootNode.getUserObject()).isInstanceOf(Directory.class);
			Directory root = (Directory) rootNode.getUserObject();
			assertThat(root.getName()).isEqualTo("My Workspace");
			assertThat(root.getPath().getFileName().toString()).isEqualTo("My Workspace");
			Component renderedRoot = tree.getCellRenderer()
				.getTreeCellRendererComponent(tree, rootNode, false, true, true, 0, true);
			assertThat(renderedRoot).isInstanceOf(JLabel.class);
			assertThat(((JLabel) renderedRoot).getText()).isEqualTo("My Workspace");
			workspacePath = root.getPath();
			temporaryFolder = workspacePath.getParent();
			assertThat(temporaryFolder.getFileName().toString()).startsWith("xide");
		}
		finally {
			GuiActionRunner.execute(editor::close);
		}
		assertThat(Files.exists(workspacePath)).isFalse();
		assertThat(Files.exists(temporaryFolder)).isFalse();
	}

	private static <T extends Component> T findComponent(Container container, Class<T> type) {
		for (Component child : container.getComponents()) {
			if (type.isInstance(child)) {
				return type.cast(child);
			}
			if (child instanceof Container nested) {
				T found = findComponent(nested, type);
				if (found != null) {
					return found;
				}
			}
		}
		return null;
	}

}
