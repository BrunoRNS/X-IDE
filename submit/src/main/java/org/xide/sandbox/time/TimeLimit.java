package org.xide.sandbox.time;

/**
 * Resolves and clamps execution timeouts supplied by a client.
 *
 * <p>
 * A missing, zero or negative request uses the configured default. Every value is capped
 * by the configured maximum so a client cannot keep the single execution slot forever.
 *
 * @param millis effective timeout in milliseconds
 * @since v1.1.0
 * @author BrunoRNS
 */
public record TimeLimit(long millis) {

	public TimeLimit {
		millis = Math.max(1, millis);
	}

	/**
	 * Resolves a timeout.
	 * @param requested timeout requested by the client, may be {@code null}
	 * @param fallback configured default
	 * @param maximum configured maximum
	 * @return the resolved timeout
	 */
	public static TimeLimit resolve(Long requested, long fallback, long maximum) {
		long value = requested == null || requested <= 0 ? fallback : requested;
		return new TimeLimit(Math.min(value, maximum));
	}

	/**
	 * Returns the timeout in seconds, rounded up, for nsjail.
	 * @return the timeout in seconds
	 */
	public long seconds() {
		return Math.max(1, (millis + 999) / 1_000);
	}

}
