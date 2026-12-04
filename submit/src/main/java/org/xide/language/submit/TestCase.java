package org.xide.language.submit;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/**
 * One input/output case of a subtask.
 *
 * @param input standard input delivered all at once, terminated with EOF
 * @param expectedOutput output the program must produce
 * @since v1.1.0
 * @author BrunoRNS
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record TestCase(String input, String expectedOutput) {

	public TestCase {
		input = input == null ? "" : input;
		expectedOutput = expectedOutput == null ? "" : expectedOutput;
	}

}
