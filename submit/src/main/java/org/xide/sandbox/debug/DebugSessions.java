package org.xide.sandbox.debug;

import java.nio.file.Path;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Level;
import java.util.logging.Logger;

import org.xide.language.debug.DebugControl;

import io.simpleide.dap.DapSession;

/**
 * Registry of running debug sessions and dispatcher for their execution controls.
 *
 * <p>
 * A session is registered by {@link DebugSandbox} after the adapter starts and removed
 * when it ends. Control commands from the student are looked up by request id and applied
 * to the SIMPLE-IDE {@link DapSession}, which exposes the same step/resume/pause
 * operations as the IDE.
 *
 * @since v1.1.0
 * @author BrunoRNS
 */
public final class DebugSessions {

	private static final Logger LOGGER = Logger.getLogger(DebugSessions.class.getName());

	private static final DebugSessions INSTANCE = new DebugSessions();

	private final Map<String, Handle> sessions = new ConcurrentHashMap<>();

	private DebugSessions() {
	}

	/**
	 * Returns the process-wide registry.
	 * @return the registry
	 */
	public static DebugSessions getInstance() {
		return INSTANCE;
	}

	/**
	 * Registers a started session.
	 * @param requestId session id
	 * @param session SIMPLE-IDE debug session
	 * @param source source file that owns the breakpoints
	 */
	public void register(String requestId, DapSession session, Path source) {
		if (requestId != null && session != null) {
			sessions.put(requestId, new Handle(session, source));
		}
	}

	/**
	 * Removes a session.
	 * @param requestId session id
	 */
	public void unregister(String requestId) {
		if (requestId != null) {
			sessions.remove(requestId);
		}
	}

	/**
	 * Applies a control command.
	 * @param control control command
	 * @return {@code true} when the session existed and the action was applied
	 */
	public boolean control(DebugControl control) {
		if (control == null || control.requestId() == null) {
			return false;
		}
		Handle handle = sessions.get(control.requestId());
		if (handle == null) {
			return false;
		}
		String action = control.action() == null ? "" : control.action().trim().toLowerCase(Locale.ROOT);
		switch (action) {
			case "resume", "continue" -> handle.session().resume();
			case "pause" -> handle.session().pause();
			case "stepover", "step-over", "next", "over" -> handle.session().stepOver();
			case "stepinto", "step-into", "into" -> handle.session().stepInto();
			case "stepout", "step-out", "out" -> handle.session().stepOut();
			case "stop", "terminate", "close" -> handle.session().close();
			case "breakpoints", "setbreakpoints", "set-breakpoints" ->
				handle.session().setBreakpoints(handle.source(), control.breakpoints());
			default -> {
				return false;
			}
		}
		return true;
	}

	/**
	 * Closes every running session; used when the worker shuts down.
	 */
	public void closeAll() {
		for (Handle handle : sessions.values()) {
			try {
				handle.session().close();
			}
			catch (RuntimeException ignored) {
				LOGGER.log(Level.FINER, "Failed to close session: {0}", ignored.getMessage());
			}
		}
		sessions.clear();
	}

	private record Handle(DapSession session, Path source) {
	}

}
