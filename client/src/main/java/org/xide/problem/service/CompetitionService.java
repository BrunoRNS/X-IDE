package org.xide.problem.service;

import java.beans.PropertyChangeListener;
import java.beans.PropertyChangeSupport;

public final class CompetitionService {

	private static final PropertyChangeSupport SUPPORT = new PropertyChangeSupport(CompetitionService.class);

	private static volatile long competitionTime = -1;

	private static volatile long competitionEndTime = -1;

	private static volatile long competitionDeadlineNanos;

	private static volatile long competitionEndDeadlineNanos;

	private CompetitionService() {
	}

	public static long getCompetitionTime() {
		long deadline = competitionDeadlineNanos;

		if (deadline == 0) {
			return competitionTime;
		}
		long remaining = (deadline - System.nanoTime() + 999_999_999L) / 1_000_000_000L;
		return Math.max(0, remaining);
	}

	public static long getCompetitionEndTime() {
		long deadline = competitionEndDeadlineNanos;

		if (deadline == 0) {
			return competitionEndTime;
		}
		long remaining = (deadline - System.nanoTime() + 999_999_999L) / 1_000_000_000L;
		return Math.max(0, remaining);
	}

	public static void setCompetitionTime(long time) {
		long previous;
		long current;

		synchronized (CompetitionService.class) {
			previous = getCompetitionTime();
			competitionDeadlineNanos = time > 0 ? System.nanoTime() + time * 1_000_000_000L : 0;
			competitionTime = time;
			current = getCompetitionTime();
		}
		SUPPORT.firePropertyChange("competitionTime", previous, current);
	}

	public static void setCompetitionEndTime(long time) {
		long previous;
		long current;

		synchronized (CompetitionService.class) {
			previous = getCompetitionEndTime();
			competitionEndDeadlineNanos = time > 0 ? System.nanoTime() + time * 1_000_000_000L : 0;
			competitionEndTime = time;
			current = getCompetitionEndTime();
		}
		SUPPORT.firePropertyChange("competitionEndTime", previous, current);
	}

	public static void clear() {
		setCompetitionTime(-1);
		setCompetitionEndTime(-1);
	}

	public static void addListener(PropertyChangeListener listener) {
		SUPPORT.addPropertyChangeListener(listener);
	}

	public static void removeListener(PropertyChangeListener listener) {
		SUPPORT.removePropertyChangeListener(listener);
	}

}