package org.xide.problem.ui;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.FlowLayout;
import java.beans.PropertyChangeListener;
import java.util.Locale;

import javax.swing.JPanel;
import javax.swing.SwingUtilities;
import javax.swing.Timer;

import org.xide.problem.service.CompetitionService;
import org.xide.ui.Container;
import org.xide.ui.PrimaryButton;

/**
 * Problems-tab panel showing the countdown to the competition start. The message is
 * rendered inside a rounded {@link Container} and the start button sits below it,
 * unlocking automatically when the countdown reaches zero.
 *
 * @since v1.0.0
 * @author LuisOtavio13
 */
public class StartCompetition extends JPanel {

	private static final long serialVersionUID = 1L;

	private static final Color ACCENT = new Color(210, 28, 43);

	private static final String NOT_CONFIGURED_MESSAGE = """
			## Competition not scheduled

			The organizer has not set a start time yet.

			The countdown will appear here as soon as it is configured.
			""";

	private final Container message = new Container("", ACCENT);

	private final PrimaryButton button = new PrimaryButton("Start Competition");

	private final Timer timer;

	private final PropertyChangeListener listener;

	private long deadline;

	private long endDeadline;

	public StartCompetition() {
		super(new BorderLayout(0, 16));
		setOpaque(false);

		add(message, BorderLayout.CENTER);

		JPanel actions = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
		actions.setOpaque(false);
		actions.add(button);
		add(actions, BorderLayout.SOUTH);

		timer = new Timer(1000, event -> {
			updateCountdowns();
		});

		listener = event -> SwingUtilities.invokeLater(this::refreshDeadlines);

		CompetitionService.addListener(listener);
		refreshDeadlines();
	}

	private void refreshDeadlines() {
		long now = System.nanoTime();

		long start = CompetitionService.getCompetitionTime();
		long end = CompetitionService.getCompetitionEndTime();

		deadline = start > 0 ? now + start * 1_000_000_000L : 0;
		endDeadline = end > 0 ? now + end * 1_000_000_000L : 0;

		if (deadline > 0 || endDeadline > 0) {
			timer.start();
		}

		updateCountdowns();
	}

	private void updateCountdowns() {
		long now = System.nanoTime();

		long startRemaining = deadline > 0 ? remainingSeconds(deadline, now) : -1;

		long endRemaining = endDeadline > 0 ? remainingSeconds(endDeadline, now) : -1;

		if (startRemaining < 0 && endRemaining < 0) {
			render(NOT_CONFIGURED_MESSAGE, false);
			timer.stop();
			return;
		}

		String markdown = """
				## Competition

				**Starts in:** %s

				**Ends in:** %s
				""".formatted(startRemaining < 0 ? "--:--:--" : formatDuration(startRemaining),
				endRemaining < 0 ? "--:--:--" : formatDuration(endRemaining));

		render(markdown, startRemaining == 0 && endRemaining != 0);

		if (startRemaining == 0 && endRemaining == 0) {
			timer.stop();
		}
	}

	private void render(String markdown, boolean enabled) {
		message.setMarkdown(markdown);
		button.setEnabled(enabled);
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

	public void dispose() {
		timer.stop();
		CompetitionService.removeListener(listener);
	}

}
