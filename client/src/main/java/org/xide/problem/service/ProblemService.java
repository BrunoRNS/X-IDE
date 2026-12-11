package org.xide.problem.service;

import java.beans.PropertyChangeListener;
import java.beans.PropertyChangeSupport;
import java.util.List;

import org.xide.problem.dto.ProblemDTO;
import org.xide.problem.dto.SubmissionDTO;

/**
 * Holds the lightweight problem list received over the WebSocket and notifies listeners
 * when it changes. PDF bytes are handled by {@link ProblemPdfService}.
 *
 * @since v1.1.0
 * @author LuisOtavio13
 */
public final class ProblemService {

	private static final PropertyChangeSupport SUPPORT = new PropertyChangeSupport(ProblemService.class);

	private static volatile List<ProblemDTO> problems = List.of();

	private static volatile List<SubmissionDTO> submissions = List.of();

	private ProblemService() {
	}

	public static List<ProblemDTO> getProblems() {
		return problems;
	}

	public static List<SubmissionDTO> getSubmissions() {
		return submissions;
	}

	public static synchronized void setProblems(List<ProblemDTO> newProblems) {
		List<ProblemDTO> previous = problems;
		problems = newProblems == null ? List.of() : List.copyOf(newProblems);
		if (!previous.equals(problems)) {
			ProblemPdfService.clear();
		}
		SUPPORT.firePropertyChange("problems", previous, problems);
	}

	public static synchronized void setSubmissions(List<SubmissionDTO> newSubmissions) {
		List<SubmissionDTO> previous = submissions;
		submissions = newSubmissions == null ? List.of() : List.copyOf(newSubmissions);
		SUPPORT.firePropertyChange("submissions", previous, submissions);
	}

	public static void clear() {
		setProblems(List.of());
		setSubmissions(List.of());
	}

	public static void addListener(PropertyChangeListener listener) {
		SUPPORT.addPropertyChangeListener(listener);
	}

	public static void removeListener(PropertyChangeListener listener) {
		SUPPORT.removePropertyChangeListener(listener);
	}

}
