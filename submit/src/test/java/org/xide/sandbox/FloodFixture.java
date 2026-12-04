package org.xide.sandbox;

import java.nio.charset.StandardCharsets;

/**
 * Test fixture that writes output until it is killed.
 *
 * @since v1.1.0
 * @author BrunoRNS
 */
public final class FloodFixture {

	private FloodFixture() {
	}

	/**
	 * Writes a line forever.
	 * @param args unused
	 */
	public static void main(String[] args) {
		byte[] line = "0123456789abcdef".getBytes(StandardCharsets.UTF_8);
		while (true) {
			System.out.write(line, 0, line.length);
			System.out.flush();
		}
	}

}
