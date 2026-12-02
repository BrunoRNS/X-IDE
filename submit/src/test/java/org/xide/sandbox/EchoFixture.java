package org.xide.sandbox;

import java.io.IOException;

/**
 * Test fixture that copies standard input to standard output until EOF.
 *
 * @since v1.1.0
 * @author BrunoRNS
 */
public final class EchoFixture {

	private EchoFixture() {
	}

	/**
	 * Copies stdin to stdout.
	 * @param args unused
	 * @throws IOException when the streams fail
	 */
	public static void main(String[] args) throws IOException {
		System.out.write(System.in.readAllBytes());
		System.out.flush();
	}

}
