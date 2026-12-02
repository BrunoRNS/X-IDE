package org.xide.language.submit;

import java.util.List;

/**
 * Payload of a {@code /submit} response.
 *
 * <p>
 * {@code subtasks} has one entry per requested subtask, in the same order, and is
 * immutable. {@code passed} is the AND of every subtask.
 *
 * @param subtasks one result per subtask, in request order
 * @param passed whether every subtask passed
 * @since v1.1.0
 * @author BrunoRNS
 */
public record SubmitResult(List<Boolean> subtasks, boolean passed) {

	public SubmitResult {
		subtasks = subtasks == null ? List.of() : List.copyOf(subtasks);
	}

	/**
	 * Builds a result and derives the overall verdict from the subtask list.
	 * @param subtasks one result per subtask
	 * @return the result with {@code passed} computed as the AND of every subtask
	 */
	public static SubmitResult of(List<Boolean> subtasks) {
		List<Boolean> copy = subtasks == null ? List.of() : List.copyOf(subtasks);
		return new SubmitResult(copy, !copy.isEmpty() && copy.stream().allMatch(value -> value.booleanValue()));
	}

}
