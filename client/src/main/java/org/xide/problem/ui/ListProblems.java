package org.xide.problem.ui;

import java.awt.BorderLayout;
import java.awt.Dimension;
import java.beans.PropertyChangeListener;

import javax.swing.DefaultListModel;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.ListSelectionModel;
import javax.swing.SwingUtilities;

import org.xide.problem.dto.ProblemDTO;
import org.xide.problem.service.ProblemPdfService;
import org.xide.problem.service.ProblemService;

/**
 * Shows the competition problems on the left and the selected problem's PDF on the right,
 * so the countdown stays visible above both.
 *
 * @since v1.0.0
 * @author LuisOtavio13
 */
public class ListProblems extends JPanel {

	private static final long serialVersionUID = 1L;

	private final PropertyChangeListener listener;

	private final DefaultListModel<ProblemDTO> model = new DefaultListModel<>();

	private final JList<ProblemDTO> list = new JList<>(model);

	private final ProblemDetails detailsPanel = new ProblemDetails();

	private final JButton backButton = new JButton("Back to problems");

	private long loadVersion;

	public ListProblems() {
		super(new BorderLayout(0, 12));
		setOpaque(false);

		list.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
		list.setVisibleRowCount(10);
		list.setFixedCellWidth(220);
		list.setFixedCellHeight(24);

		list.setCellRenderer((source, problem, index, selected, focus) -> {
			JLabel label = new JLabel(problem.title());
			label.setOpaque(true);

			if (selected) {
				label.setBackground(source.getSelectionBackground());
				label.setForeground(source.getSelectionForeground());
			}
			else {
				label.setBackground(source.getBackground());
				label.setForeground(source.getForeground());
			}

			return label;
		});

		list.addListSelectionListener(event -> {
			if (!event.getValueIsAdjusting()) {
				ProblemDTO selected = list.getSelectedValue();
				if (selected != null) {
					showProblem(selected);
				}
			}
		});

		JScrollPane listScroll = new JScrollPane(list);
		listScroll.setPreferredSize(new Dimension(240, 0));
		add(listScroll, BorderLayout.WEST);

		add(detailsPanel, BorderLayout.CENTER);

		backButton.setVisible(false);
		backButton.addActionListener(event -> showList());
		add(backButton, BorderLayout.SOUTH);

		listener = event -> SwingUtilities.invokeLater(this::renderProblems);
		ProblemService.addListener(listener);
		renderProblems();
	}

	private void showProblem(ProblemDTO problem) {
		long version = ++loadVersion;

		backButton.setVisible(true);
		detailsPanel.setLoading(problem.title());

		ProblemPdfService.load(problem, data -> {
			if (version == loadVersion) {
				detailsPanel.setProblem(problem.title(), data);
			}
		}, error -> {
			if (version == loadVersion) {
				detailsPanel.setError(problem.title(), errorMessage(error));
			}
		});
	}

	private void showList() {
		loadVersion++;
		list.clearSelection();
		detailsPanel.reset();
		backButton.setVisible(false);
	}

	private void renderProblems() {
		model.clear();
		for (ProblemDTO problem : ProblemService.getProblems()) {
			model.addElement(problem);
		}
		revalidate();
		repaint();
	}

	private static String errorMessage(Throwable error) {
		String message = error.getMessage();
		return message == null || message.isBlank() ? error.getClass().getSimpleName() : message;
	}

	public void dispose() {
		loadVersion++;
		ProblemService.removeListener(listener);
		detailsPanel.dispose();
	}

}