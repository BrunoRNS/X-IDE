package org.xide.editor.ui;

import java.awt.FlowLayout;

import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;

import org.xide.problem.dto.ProblemDTO;

/**
 * Test, debug and submit controls for the exam editor.
 *
 * @since v1.1.0
 * @author BrunoRNS
 */
public final class EditorActionBar extends JPanel {

	private static final long serialVersionUID = 1L;

	private final JButton testButton = new JButton("Test");

	private final JButton debugButton = new JButton("Debug");

	private final JButton submitButton = new JButton("Submit");

	private final ProblemSelector problemSelector;

	public EditorActionBar(Runnable testAction, Runnable debugAction, Runnable submitAction,
			Runnable selectionChanged) {
		super(new FlowLayout(FlowLayout.LEADING, 8, 6));
		problemSelector = new ProblemSelector(selectionChanged);
		add(testButton);
		add(debugButton);
		add(submitButton);
		add(new JLabel("Problem:"));
		add(problemSelector);
		testButton.addActionListener(event -> testAction.run());
		debugButton.addActionListener(event -> debugAction.run());
		submitButton.addActionListener(event -> submitAction.run());
		problemSelector.addActionListener(event -> selectionChanged.run());
	}

	/**
	 * Applies the availability of each action.
	 * @param test whether testing is available
	 * @param debug whether debugging is available
	 * @param submit whether submission is available
	 */
	public void setActionStates(boolean test, boolean debug, boolean submit) {
		testButton.setEnabled(test);
		debugButton.setEnabled(debug);
		submitButton.setEnabled(submit);
	}

	/**
	 * Returns the selected problem.
	 * @return the selected problem, or {@code null} when none is available
	 */
	public ProblemDTO selectedProblem() {
		return problemSelector.selectedProblem();
	}

	public void close() {
		problemSelector.close();
	}

}
