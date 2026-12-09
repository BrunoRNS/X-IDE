package org.xide.editor.ui;

import java.awt.Component;
import java.awt.Dimension;
import java.beans.PropertyChangeListener;
import java.util.Objects;

import javax.swing.DefaultListCellRenderer;
import javax.swing.JComboBox;
import javax.swing.JList;
import javax.swing.SwingUtilities;

import org.xide.problem.dto.ProblemDTO;
import org.xide.problem.service.ProblemService;

/**
 * Problem chooser bound to {@link ProblemService}. It keeps the current selection when
 * the service publishes a new problem list and notifies once the list has been rebuilt.
 *
 * @since v1.1.0
 * @author BrunoRNS
 */
public final class ProblemSelector extends JComboBox<ProblemDTO> implements AutoCloseable {

	private static final long serialVersionUID = 1L;

	private final transient PropertyChangeListener problemsListener = event -> SwingUtilities
		.invokeLater(this::refreshAndNotify);

	private final transient Runnable selectionChanged;

	public ProblemSelector(Runnable selectionChanged) {
		this.selectionChanged = selectionChanged;
		setPreferredSize(new Dimension(220, getPreferredSize().height));
		setRenderer(new ProblemRenderer());
		ProblemService.addListener(problemsListener);
		refresh();
	}

	/**
	 * Rebuilds the item list and restores the previous selection when it still exists.
	 */
	public void refresh() {
		ProblemDTO previous = selectedProblem();
		removeAllItems();
		ProblemDTO restored = null;
		for (ProblemDTO problem : ProblemService.getProblems()) {
			addItem(problem);
			if (previous != null && Objects.equals(previous.id(), problem.id())) {
				restored = problem;
			}
		}
		if (restored != null) {
			setSelectedItem(restored);
		}
		else if (getItemCount() > 0) {
			setSelectedIndex(0);
		}
	}

	/**
	 * Returns the selected problem.
	 * @return the selected problem, or {@code null} when none is available
	 */
	public ProblemDTO selectedProblem() {
		return (ProblemDTO) getSelectedItem();
	}

	@Override
	public void close() {
		ProblemService.removeListener(problemsListener);
	}

	private void refreshAndNotify() {
		refresh();
		selectionChanged.run();
	}

	private static final class ProblemRenderer extends DefaultListCellRenderer {

		private static final long serialVersionUID = 1L;

		@Override
		public Component getListCellRendererComponent(JList<?> list, Object value, int index, boolean isSelected,
				boolean cellHasFocus) {
			String title = value instanceof ProblemDTO problem ? problem.title() : "";
			return super.getListCellRendererComponent(list, title == null ? "" : title, index, isSelected,
					cellHasFocus);
		}

	}

}
