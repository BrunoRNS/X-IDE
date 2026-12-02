package org.xide;

import java.util.Map;

/**
 * Optional execution feature attached to the worker runtime.
 *
 * <p>
 * The core worker only knows how to authenticate, queue and execute a task. Each
 * execution mode ({@code test}, {@code submit}, {@code debug}) is a feature that
 * contributes its own routes and status fields. Features depend on the core and never on
 * each other, so a branch can contain any subset of them.
 *
 * <p>
 * A controller that implements this interface is only registered when its {@link #role()}
 * is enabled by {@code SUBMIT_ROLES}. The same image can therefore run a single feature
 * on its own or every feature together.
 *
 * @since v1.1.0
 * @author BrunoRNS
 */
public interface WorkerFeature {

	/**
	 * Role name used by {@code SUBMIT_ROLES} to enable this feature.
	 * @return the role name
	 */
	String role();

	/**
	 * Extra fields merged into the {@code /sandbox/status} payload.
	 * @return status fields, never {@code null}
	 */
	default Map<String, Object> status() {
		return Map.of();
	}

	/**
	 * Releases feature resources when the worker shuts down.
	 */
	default void close() {
	}

}
