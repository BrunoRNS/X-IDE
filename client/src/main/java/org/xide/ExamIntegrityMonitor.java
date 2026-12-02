package org.xide;

import java.awt.AWTEvent;
import java.awt.KeyboardFocusManager;
import java.awt.Toolkit;
import java.awt.Window;
import java.awt.event.AWTEventListener;
import java.awt.event.WindowEvent;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Monitors exam-session integrity on the desktop client. Watches window focus changes
 * and, on Linux, active-TTY switches, and terminates the client ({@code System.exit(3)})
 * when a violation is detected after a short grace period. Started with {@link #start()}
 * when a session begins and stopped with {@link #stop()} when returning to the login
 * screen.
 *
 * @since v1.0.0
 * @author LuisOtavio13
 */
public final class ExamIntegrityMonitor {

	private static final Path ACTIVE_TTY = Path.of("/sys/class/tty/tty0/active");

	private static final AtomicBoolean VIOLATION_REPORTED = new AtomicBoolean();

	private static final AtomicBoolean STARTED = new AtomicBoolean();

	private static final AtomicBoolean ARMED = new AtomicBoolean(false);

	private static final ScheduledExecutorService SCHEDULER = Executors.newSingleThreadScheduledExecutor(task -> {
		Thread thread = new Thread(task, "exam-integrity-monitor");
		thread.setDaemon(true);
		return thread;
	});

	private static final AtomicReference<ScheduledFuture<?>> PENDING_VIOLATION = new AtomicReference<>();

	private static final AtomicReference<AWTEventListener> FOCUS_LISTENER = new AtomicReference<>();

	private static final AtomicReference<ScheduledFuture<?>> TTY_MONITOR = new AtomicReference<>();

	private ExamIntegrityMonitor() {
	}

	public static synchronized void start() {
		if (!STARTED.compareAndSet(false, true)) {
			return;
		}
		monitorWindowFocus();
		if (System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("linux")) {
			monitorLinuxTty();
		}
	}

	/** Stops monitoring so the client can return to the login screen safely. */
	public static synchronized void stop() {
		if (!STARTED.compareAndSet(true, false)) {
			return;
		}

		AWTEventListener focusListener = FOCUS_LISTENER.getAndSet(null);
		if (focusListener != null) {
			Toolkit.getDefaultToolkit().removeAWTEventListener(focusListener);
		}

		ScheduledFuture<?> ttyMonitor = TTY_MONITOR.getAndSet(null);
		if (ttyMonitor != null) {
			ttyMonitor.cancel(false);
		}

		cancelPendingViolation();
		ARMED.set(false);
	}

	private static void monitorWindowFocus() {
		Window currentActive = KeyboardFocusManager.getCurrentKeyboardFocusManager().getActiveWindow();

		if (isClientWindow(currentActive)) {
			ARMED.set(true);
		}

		AWTEventListener listener = event -> {
			if (!(event instanceof WindowEvent windowEvent)) {
				return;
			}

			if (windowEvent.getID() != WindowEvent.WINDOW_LOST_FOCUS) {
				return;
			}

			if (!ARMED.get()) {
				return;
			}

			Window opposite = windowEvent.getOppositeWindow();

			// Transição entre janelas pertencentes ao próprio X-IDE.
			if (isClientWindow(opposite)) {
				return;
			}

			scheduleViolation("An X-IDE window lost focus.");
		};

		FOCUS_LISTENER.set(listener);

		Toolkit.getDefaultToolkit().addAWTEventListener(listener, AWTEvent.WINDOW_FOCUS_EVENT_MASK);
	}

	private static void scheduleViolation(String reason) {
		if (PENDING_VIOLATION.get() != null) {
			return;
		}

		ScheduledFuture<?> task = SCHEDULER.schedule(() -> {
			PENDING_VIOLATION.set(null);

			if (!STARTED.get()) {
				return;
			}

			Window active = KeyboardFocusManager.getCurrentKeyboardFocusManager().getActiveWindow();

			if (active != null && !isClientWindow(active)) {
				endExam(reason);
			}
		}, 1000, TimeUnit.MILLISECONDS);

		PENDING_VIOLATION.set(task);
	}

	private static void cancelPendingViolation() {
		ScheduledFuture<?> pending = PENDING_VIOLATION.getAndSet(null);
		if (pending != null) {
			pending.cancel(false);
		}
	}

	private static void monitorLinuxTty() {
		String initialTty = readActiveTty();
		if (initialTty == null) {
			System.err.println("TTY monitoring is unavailable; window focus monitoring remains active.");
			return;
		}
		TTY_MONITOR.set(SCHEDULER.scheduleAtFixedRate(() -> {
			String activeTty = readActiveTty();
			if (activeTty != null && !initialTty.equals(activeTty)) {
				endExam("The active Linux TTY changed during the exam.");
			}
		}, 100, 100, TimeUnit.MILLISECONDS));
	}

	private static String readActiveTty() {
		try {
			String activeTty = Files.readString(ACTIVE_TTY).trim();
			return activeTty.isEmpty() ? null : activeTty;
		}
		catch (IOException ignored) {
			return null;
		}
	}

	private static boolean isClientWindow(Window window) {
		for (Window current = window; current != null; current = current.getOwner()) {
			if (current.getClass().getName().startsWith("org.xide.")) {
				return true;
			}
		}
		return false;
	}

	private static void endExam(String reason) {
		if (VIOLATION_REPORTED.compareAndSet(false, true)) {
			System.err.println("Exam ended: " + reason);
			System.exit(3);
		}
	}

}
