package org.xide.editor.service.transport;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Creates the daemon worker threads used by the editor's execution features.
 *
 * @since v1.1.0
 * @author BrunoRNS
 */
public final class EditorExecutors {

	private EditorExecutors() {
	}

	/**
	 * Creates a single-thread executor with a named daemon thread.
	 * @param threadName worker thread name
	 * @return the new executor
	 */
	public static ExecutorService newSingleThread(String threadName) {
		return Executors.newSingleThreadExecutor(task -> {
			Thread thread = new Thread(task, threadName);
			thread.setDaemon(true);
			return thread;
		});
	}

}
