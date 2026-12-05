package org.xide.editor.ui.explorer;

import java.awt.Component;

import javax.swing.JTree;
import javax.swing.tree.DefaultMutableTreeNode;
import javax.swing.tree.DefaultTreeCellRenderer;

import io.simpleide.ui.icon.MaterialIcons;

/**
 * Renders workspace entries with the bundled SIMPLE-IDE Material file icons.
 *
 * @since v1.1.0
 * @author BrunoRNS
 */
public final class WorkspaceTreeCellRenderer extends DefaultTreeCellRenderer {

	private static final long serialVersionUID = 1L;

	@Override
	public Component getTreeCellRendererComponent(JTree tree, Object value, boolean selected, boolean expanded,
			boolean leaf, int row, boolean hasFocus) {
		super.getTreeCellRendererComponent(tree, value, selected, expanded, leaf, row, hasFocus);
		if (value instanceof DefaultMutableTreeNode node && node.getUserObject() instanceof WorkspaceEntry entry) {
			setIcon(entry.directory() ? MaterialIcons.forDirectory(entry.path(), expanded)
					: MaterialIcons.forFile(entry.path()));
		}
		return this;
	}

}
