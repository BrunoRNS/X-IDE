package org.xide.problem.ui;

import java.awt.BorderLayout;
import java.awt.Dimension;
import java.beans.PropertyChangeListener;
import java.util.List;

import javax.swing.DefaultListModel;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.ListSelectionModel;
import javax.swing.SwingUtilities;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.xide.client.sockets.WebSocketClient;
import org.xide.problem.dto.DtoGetSubmission;
import org.xide.problem.dto.ProblemDTO;
import org.xide.problem.service.ProblemPdfService;
import org.xide.problem.service.ProblemService;

/**
 * Shows the competition problems on the left and the selected problem's PDF on the right,
 * so the countdown stays visible above both.
 *
 * @since v1.1.0
 * @author LuisOtavio13
 */
public final class ListProblems extends JPanel {

	private static final long serialVersionUID = 1L;

	private final transient PropertyChangeListener listener;

	private final transient PropertyChangeListener submissionListener;

	private final DefaultListModel<ProblemDTO> model = new DefaultListModel<>();

	private final JList<ProblemDTO> list = new JList<>(model);

	private final ProblemDetails detailsPanel = new ProblemDetails();

	private static final Logger LOG = LoggerFactory.getLogger(ListProblems.class);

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

		listener = event -> SwingUtilities.invokeLater(this::renderProblems);
		submissionListener = event -> {
			if ("submissions".equals(event.getPropertyName())) {
				SwingUtilities.invokeLater(() -> detailsPanel.setSubmissions(ProblemService.getSubmissions()));
			}
		};
		ProblemService.addListener(listener);
		ProblemService.addListener(submissionListener);
		renderProblems();
	}

	private void showProblem(ProblemDTO problem) {
		long version = ++loadVersion;
		detailsPanel.setLoading(problem.title());
		ProblemService.setSubmissions(List.of());

		try {
			WebSocketClient.getInstance().sendRequest("/problem/submission/me", new DtoGetSubmission(problem.id()));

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
		catch (Exception e) {
			LOG.error("Failed to request submissions for problem {}", problem.id(), e);
		}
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
		ProblemService.removeListener(submissionListener);
		detailsPanel.dispose();
	}

}