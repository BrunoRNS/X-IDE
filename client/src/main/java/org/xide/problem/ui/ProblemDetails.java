package org.xide.problem.ui;

import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.util.List;

import javax.swing.BorderFactory;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.JToolBar;
import javax.swing.SwingConstants;
import javax.swing.table.AbstractTableModel;

import org.icepdf.ri.common.SwingController;
import org.icepdf.ri.common.SwingViewBuilder;
import org.icepdf.ri.util.ViewerPropertiesManager;
import org.xide.problem.dto.SubmissionDTO;

/**
 * Renders the selected competition problem PDF, showing loading and error states while
 * the file is downloaded on demand. The IcePDF viewer is built lazily on the first
 * problem opened, so constructing this panel (for example when the competition starts)
 * stays lightweight and does not block the Event Dispatch Thread.
 *
 * @since v1.1.0
 * @author LuisOtavio13
 */
public final class ProblemDetails extends JPanel {

	private static final long serialVersionUID = 1L;

	private static final String VIEWER = "viewer";

	private static final String STATUS = "status";

	private final JLabel title = new JLabel("", SwingConstants.CENTER);

	private final JLabel status = new JLabel("Select a problem", SwingConstants.CENTER);

	private final CardLayout cardLayout = new CardLayout();

	private final JPanel cards = new JPanel(cardLayout);

	private static final String EMPTY_SUBMISSIONS = "empty-submissions";

	private static final String SUBMISSION_TABLE = "submission-table";

	private final SubmissionTableModel submissionModel = new SubmissionTableModel();

	private final CardLayout submissionLayout = new CardLayout();

	private final JPanel submissionCards = new JPanel(submissionLayout);

	private transient SwingController controller;

	public ProblemDetails() {
		super(new BorderLayout());

		cards.add(status, STATUS);

		JPanel header = new JPanel(new BorderLayout(0, 8));
		header.setOpaque(false);
		header.setBorder(BorderFactory.createEmptyBorder(0, 0, 8, 0));
		header.add(title, BorderLayout.NORTH);

		JLabel submissionsTitle = new JLabel("Your submissions");
		JTable submissionsTable = new JTable(submissionModel);
		submissionsTable.setFillsViewportHeight(true);
		submissionsTable.setRowSelectionAllowed(false);
		submissionsTable.setPreferredScrollableViewportSize(new Dimension(0, 88));
		JScrollPane submissionsScroll = new JScrollPane(submissionsTable);
		submissionCards.add(new JLabel("No submissions for this problem yet.", SwingConstants.CENTER),
				EMPTY_SUBMISSIONS);
		submissionCards.add(submissionsScroll, SUBMISSION_TABLE);

		JPanel submissions = new JPanel(new BorderLayout(0, 4));
		submissions.setOpaque(false);
		submissions.add(submissionsTitle, BorderLayout.NORTH);
		submissions.add(submissionCards, BorderLayout.CENTER);
		header.add(submissions, BorderLayout.CENTER);

		add(header, BorderLayout.NORTH);
		add(cards, BorderLayout.CENTER);
		cardLayout.show(cards, STATUS);
		submissionLayout.show(submissionCards, EMPTY_SUBMISSIONS);
	}

	/** Displays the selected problem's submissions above its PDF. */
	public void setSubmissions(List<SubmissionDTO> submissions) {
		submissionModel.setSubmissions(submissions);
		submissionLayout.show(submissionCards,
				submissionModel.getRowCount() == 0 ? EMPTY_SUBMISSIONS : SUBMISSION_TABLE);
		revalidate();
		repaint();
	}

	/**
	 * Shows a loading message while the PDF is being downloaded. The IcePDF viewer is
	 * built here, on the first problem opened, so it is realized in the container before
	 * the document is loaded and the page renders correctly.
	 */
	public void setLoading(String problemTitle) {
		setSubmissions(List.of());
		ensureViewer();
		title.setText(problemTitle);
		status.setText("Loading problem...");
		cardLayout.show(cards, STATUS);
		validate();
	}

	/** Resets the panel to its initial, empty state. */
	public void reset() {
		setSubmissions(List.of());
		title.setText("");
		status.setText("Select a problem");
		cardLayout.show(cards, STATUS);
	}

	public void setError(String problemTitle, String message) {
		title.setText(problemTitle);
		status.setText("<html><center>Could not load the problem PDF.<br>" + escapeHtml(message) + "</center></html>");
		cardLayout.show(cards, STATUS);
	}

	/** Opens the PDF bytes in the IcePDF viewer, building the viewer on first use. */
	public void setProblem(String problemTitle, byte[] problemData) {
		if (problemData == null || problemData.length == 0) {
			setError(problemTitle, "The server returned an empty PDF.");
			return;
		}

		title.setText(problemTitle);
		try {
			SwingController viewer = ensureViewer();
			validate();
			if (viewer.getDocumentViewController().getDocument() != null) {
				viewer.closeDocument();
			}
			viewer.openDocument(problemData, 0, problemData.length, problemTitle, null);

			viewer.setToolBarVisible(true);
			viewer.setUtilityPaneVisible(false);
			cardLayout.show(cards, VIEWER);
		}
		catch (RuntimeException e) {
			setError(problemTitle, e.getMessage());
		}
	}

	/** Releases the IcePDF document and viewer resources, when they were created. */
	public void dispose() {
		if (controller != null) {
			controller.dispose();
			controller = null;
		}
	}

	private SwingController ensureViewer() {
		SwingController current = controller;
		if (current != null) {
			return current;
		}
		current = new SwingController();

		ViewerPropertiesManager properties = ViewerPropertiesManager.getInstance();
		properties.setBoolean(ViewerPropertiesManager.PROPERTY_SHOW_STATUSBAR, false);

		SwingViewBuilder factory = new SwingViewBuilder(current, properties) {
			@Override
			public JToolBar buildCompleteToolBar(boolean embeddableComponent) {
				JToolBar toolbar = new JToolBar();
				toolbar.setLayout(new FlowLayout(FlowLayout.LEFT, 4, 2));
				toolbar.setFloatable(false);

				JToolBar pageNav = buildPageNavigationToolBar();
				if (pageNav != null) {
					toolbar.add(pageNav);
				}

				JToolBar zoom = buildZoomToolBar();
				if (zoom != null) {
					toolbar.add(zoom);
				}

				return toolbar;
			}
		};

		JPanel viewerComponentPanel = factory.buildViewerPanel();

		viewerComponentPanel.getInputMap(WHEN_ANCESTOR_OF_FOCUSED_COMPONENT).clear();

		current.setUtilityPaneVisible(false);

		cards.add(viewerComponentPanel, VIEWER);
		controller = current;
		return current;
	}

	private static String escapeHtml(String value) {
		if (value == null) {
			return "";
		}
		return value.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
	}

	private static final class SubmissionTableModel extends AbstractTableModel {

		private static final long serialVersionUID = 1L;

		private static final String[] COLUMNS = { "Status", "Date" };

		private List<SubmissionDTO> submissions = List.of();

		private void setSubmissions(List<SubmissionDTO> submissions) {
			this.submissions = List.copyOf(submissions);
			fireTableDataChanged();
		}

		@Override
		public int getRowCount() {
			return submissions.size();
		}

		@Override
		public int getColumnCount() {
			return COLUMNS.length;
		}

		@Override
		public String getColumnName(int column) {
			return COLUMNS[column];
		}

		@Override
		public Object getValueAt(int rowIndex, int columnIndex) {
			SubmissionDTO submission = submissions.get(rowIndex);
			return switch (columnIndex) {
				case 0 -> submission.state() == null ? "" : submission.state();
				case 1 -> submission.date() == null ? "" : submission.date();
				default -> throw new IndexOutOfBoundsException("Unknown submission column: " + columnIndex);
			};
		}

	}

}