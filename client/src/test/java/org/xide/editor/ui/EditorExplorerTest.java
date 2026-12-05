package org.xide.editor.ui;

import java.awt.Component;
import java.awt.Container;
import java.awt.event.MouseAdapter;
import java.nio.file.Path;
import java.util.List;

import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JTree;
import javax.swing.tree.DefaultMutableTreeNode;
import javax.swing.tree.TreeCellRenderer;

import static org.assertj.core.api.Assertions.assertThat;

import org.assertj.swing.edt.GuiActionRunner;
import org.junit.jupiter.api.Test;
import org.xide.editor.service.AllowedLanguagesService;
import org.xide.editor.ui.explorer.WorkspaceEntry;
import org.xide.editor.ui.explorer.WorkspaceTreeCellRenderer;

/**
 * UI assertions for workspace creation and navigation controls.
 *
 * @since v1.1.0
 * @author BrunoRNS
 */
class EditorExplorerTest {

	@Test
	void keepsNewFileClickableAndRestoresTreeContextAndDragSupportWithoutAnAllowlist() {
		List<org.xide.editor.dto.AllowedLanguageDTO> previousLanguages = AllowedLanguagesService.getAllowedLanguages();
		AllowedLanguagesService.setAllowedLanguages(List.of());
		Editor editor = GuiActionRunner.execute(Editor::new);
		try {
			JButton newFile = findButton(editor, "New File");
			JTree tree = findTree(editor);

			assertThat(newFile.isEnabled()).isTrue();
			JLabel workspaceLabel = findLabel(editor, "My Workspace");
			assertThat(newFile.getParent()).isNotSameAs(workspaceLabel.getParent());
			assertThat(workspaceLabel.getFont().isBold()).isTrue();
			assertThat(workspaceLabel.getFont().getSize()).isGreaterThanOrEqualTo(16);
			assertThat(tree.getTransferHandler()).isNotNull();
			assertThat(tree.getCellRenderer()).isInstanceOf(WorkspaceTreeCellRenderer.class);
			TreeCellRenderer renderer = tree.getCellRenderer();
			Component renderedRoot = renderer.getTreeCellRendererComponent(tree, tree.getModel().getRoot(), false, true,
					false, 0, false);
			assertThat(renderedRoot).isInstanceOf(JLabel.class);
			assertThat(((JLabel) renderedRoot).getIcon()).isNotNull();
			Component renderedFile = renderer.getTreeCellRendererComponent(tree,
					new DefaultMutableTreeNode(new WorkspaceEntry(Path.of("main.java"), "main.java", false)), false,
					false, true, 1, false);
			assertThat(renderedFile).isInstanceOf(JLabel.class);
			assertThat(((JLabel) renderedFile).getIcon()).isNotNull();
			assertThat(tree.getMouseListeners()).anyMatch(listener -> listener instanceof MouseAdapter);
		}
		finally {
			GuiActionRunner.execute(editor::close);
			AllowedLanguagesService.setAllowedLanguages(previousLanguages);
		}
	}

	private static JButton findButton(Container container, String text) {
		JButton button = findButtonOrNull(container, text);
		if (button == null) {
			throw new AssertionError("Could not find button: " + text);
		}
		return button;
	}

	private static JButton findButtonOrNull(Container container, String text) {
		for (Component child : container.getComponents()) {
			if (child instanceof JButton button && text.equals(button.getText())) {
				return button;
			}
			if (child instanceof Container nested) {
				JButton found = findButtonOrNull(nested, text);
				if (found != null) {
					return found;
				}
			}
		}
		return null;
	}

	private static JTree findTree(Container container) {
		for (Component child : container.getComponents()) {
			if (child instanceof JTree tree) {
				return tree;
			}
			if (child instanceof Container nested) {
				JTree found = findTreeOrNull(nested);
				if (found != null) {
					return found;
				}
			}
		}
		throw new AssertionError("Could not find workspace tree.");
	}

	private static JLabel findLabel(Container container, String text) {
		for (Component child : container.getComponents()) {
			if (child instanceof JLabel label && text.equals(label.getText())) {
				return label;
			}
			if (child instanceof Container nested) {
				JLabel found = findLabelOrNull(nested, text);
				if (found != null) {
					return found;
				}
			}
		}
		throw new AssertionError("Could not find label: " + text);
	}

	private static JLabel findLabelOrNull(Container container, String text) {
		for (Component child : container.getComponents()) {
			if (child instanceof JLabel label && text.equals(label.getText())) {
				return label;
			}
			if (child instanceof Container nested) {
				JLabel found = findLabelOrNull(nested, text);
				if (found != null) {
					return found;
				}
			}
		}
		return null;
	}

	private static JTree findTreeOrNull(Container container) {
		for (Component child : container.getComponents()) {
			if (child instanceof JTree tree) {
				return tree;
			}
			if (child instanceof Container nested) {
				JTree found = findTreeOrNull(nested);
				if (found != null) {
					return found;
				}
			}
		}
		return null;
	}

}
