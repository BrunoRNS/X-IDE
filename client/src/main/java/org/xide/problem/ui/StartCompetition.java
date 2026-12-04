package org.xide.problem.ui;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.FlowLayout;
import java.beans.PropertyChangeListener;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.logging.Level;
import java.util.logging.Logger;

import javax.swing.JPanel;
import javax.swing.SwingUtilities;
import javax.swing.Timer;

import org.xide.client.sockets.WebSocketClient;
import org.xide.problem.service.CompetitionService;
import org.xide.problem.service.ProblemService;
import org.xide.ui.Container;
import org.xide.ui.PrimaryButton;

/**
 * Problems-tab panel showing the countdown to the competition start. The message is
 * rendered inside a rounded {@link Container} and the start button sits below it,
 * unlocking automatically when the countdown reaches zero.
 *
 * @since v1.1.0
 * @author LuisOtavio13
 */
public final class StartCompetition extends JPanel {

	private static final Logger logger = Logger.getLogger(StartCompetition.class.getName());

	private static final long serialVersionUID = 1L;

	private static final Color ACCENT = new Color(210, 28, 43);

	private static final String NOT_CONFIGURED_MESSAGE = loadMessage("start-competition-not-configured.md");

	private static final String COUNTDOWN_TEMPLATE = loadMessage("start-competition-countdown.md");

	private static final String PROBLEMS_UNAVAILABLE_MESSAGE = loadMessage("start-competition-unavailable.md");

	private final Container message = new Container("", ACCENT);

	private final PrimaryButton button = new PrimaryButton("Start Competition");

	private final Timer timer;

	private final transient PropertyChangeListener listener;

	private final transient PropertyChangeListener problemsListener;

	private final Timer problemsTimeout;

	private long deadline;

	private final JPanel actions = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));

	private ListProblems listProblems;

	private long endDeadline;

	private boolean waitingForProblems;

	private boolean canStart;

	public StartCompetition() {
		super(new BorderLayout(0, 16));
		setOpaque(false);

		actions.setOpaque(false);
		actions.add(button);
		add(message, BorderLayout.NORTH);
		add(actions, BorderLayout.SOUTH);

		timer = new Timer(1000, event -> updateCountdowns());

		problemsTimeout = new Timer(5_000, event -> onProblemsTimeout());
		problemsTimeout.setRepeats(false);

		listener = event -> SwingUtilities.invokeLater(this::refreshDeadlines);
		problemsListener = event -> SwingUtilities.invokeLater(this::showProblems);

		CompetitionService.addListener(listener);
		ProblemService.addListener(problemsListener);

		configureButton();
		refreshDeadlines();
	}

	private void refreshDeadlines() {
		long now = System.nanoTime();

		long start = CompetitionService.getCompetitionTime();
		long end = CompetitionService.getCompetitionEndTime();

		deadline = start >= 0 ? now + start * 1_000_000_000L : -1;
		endDeadline = end >= 0 ? now + end * 1_000_000_000L : -1;

		if (listProblems == null && (deadline > 0 || endDeadline > 0)) {
			timer.start();
		}

		updateCountdowns();
	}

	private void updateCountdowns() {
		long now = System.nanoTime();

		long startRemaining = deadline >= 0 ? remainingSeconds(deadline, now) : -1;

		long endRemaining = endDeadline >= 0 ? remainingSeconds(endDeadline, now) : -1;

		if (startRemaining < 0 && endRemaining < 0) {
			render(NOT_CONFIGURED_MESSAGE, false);
			timer.stop();
			return;
		}

		String markdown = COUNTDOWN_TEMPLATE.formatted(startRemaining < 0 ? "--:--:--" : formatDuration(startRemaining),
				endRemaining < 0 ? "--:--:--" : formatDuration(endRemaining));

		render(markdown, startRemaining == 0 && endRemaining != 0);

		if (startRemaining == 0 && endRemaining == 0) {
			timer.stop();
		}
	}

	private void render(String markdown, boolean canStartNow) {
		message.setMarkdown(markdown);
		canStart = canStartNow;
		button.setEnabled(canStartNow && !waitingForProblems && listProblems == null);
	}

	static String formatDuration(long totalSeconds) {
		long hours = totalSeconds / 3600;
		long minutes = (totalSeconds % 3600) / 60;
		long seconds = totalSeconds % 60;
		return String.format(Locale.ROOT, "%02d:%02d:%02d", hours, minutes, seconds);
	}

	static long remainingSeconds(long deadlineNanos, long nowNanos) {
		long nanos = deadlineNanos - nowNanos;

		if (nanos <= 0) {
			return 0;
		}
		return (nanos + 999_999_999L) / 1_000_000_000L;
	}

	private static String loadMessage(String fileName) {
		String resource = "/org/xide/problem/ui/" + fileName;
		try (InputStream input = StartCompetition.class.getResourceAsStream(resource)) {
			if (input == null) {
				throw new IllegalStateException("Message resource not found: " + resource);
			}
			return new String(input.readAllBytes(), StandardCharsets.UTF_8);
		}
		catch (IOException e) {
			throw new UncheckedIOException("Failed to read message resource: " + resource, e);
		}
	}

	public void dispose() {
		timer.stop();
		problemsTimeout.stop();
		CompetitionService.removeListener(listener);
		ProblemService.removeListener(problemsListener);
		if (listProblems != null) {
			listProblems.dispose();
		}
	}

	private void configureButton() {
		button.addActionListener(event -> requestProblems());
	}

	private void requestProblems() {
		if (waitingForProblems || listProblems != null) {
			return;
		}

		waitingForProblems = true;
		button.setEnabled(false);

		if (!ProblemService.getProblems().isEmpty()) {
			showProblems();
			return;
		}

		try {
			WebSocketClient.getInstance().sendRequest("/competition/problem/list", (String) null);
			problemsTimeout.restart();
		}
		catch (Exception e) {
			waitingForProblems = false;
			button.setEnabled(canStart);
			logger.log(Level.SEVERE, "Failed to request problems", e);
		}
	}

	private void showProblems() {
		if (!waitingForProblems || listProblems != null || ProblemService.getProblems().isEmpty()) {
			return;
		}

		waitingForProblems = false;
		problemsTimeout.stop();
		timer.stop();

		listProblems = new ListProblems();
		add(listProblems, BorderLayout.CENTER);
		actions.setVisible(false);

		revalidate();
		repaint();
	}

	private void onProblemsTimeout() {
		if (!waitingForProblems) {
			return;
		}

		waitingForProblems = false;
		render(PROBLEMS_UNAVAILABLE_MESSAGE, canStart);
	}

}
