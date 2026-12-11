package org.xide.language.submit;

import java.util.List;
import java.util.Objects;

/**
 * Payload of a {@code /submit} response.
 *
 * <p>
 * {@code subtasks} and {@code subtaskResults} have one entry per requested subtask, in
 * the same order, and are immutable. {@code passed} is the AND of every subtask.
 *
 * @param subtasks one result per subtask, in request order
 * @param passed whether every subtask passed
 * @param subtaskResults detailed verdict per subtask, in request order
 * @since v1.1.0
 * @author BrunoRNS
 */
public record SubmitResult(List<Boolean> subtasks, boolean passed, List<SubtaskResult> subtaskResults) {

	public SubmitResult {
		subtasks = subtasks == null ? List.of() : List.copyOf(subtasks);
		subtaskResults = subtaskResults == null ? List.of() : List.copyOf(subtaskResults);
	}

	public SubmitResult(List<Boolean> subtasks, boolean passed) {
		this(subtasks, passed, basicResults(subtasks));
	}

	/**
	 * Builds a result and derives the overall verdict from the subtask list.
	 * @param subtasks one result per subtask
	 * @return the result with {@code passed} computed as the AND of every subtask
	 */
	public static SubmitResult of(List<Boolean> subtasks) {
		List<Boolean> copy = subtasks == null ? List.of() : List.copyOf(subtasks);
		return new SubmitResult(copy, !copy.isEmpty() && copy.stream().allMatch(Boolean::booleanValue),
				basicResults(copy));
	}

	public static SubmitResult ofResults(List<SubtaskResult> results) {
		List<SubtaskResult> copy = results == null ? List.of() : List.copyOf(results);
		List<Boolean> subtasks = copy.stream().map(SubtaskResult::passed).toList();
		return new SubmitResult(subtasks, !copy.isEmpty() && copy.stream().allMatch(SubtaskResult::passed), copy);
	}

	public static SubmitResult compilationFailure(int subtaskCount, String diagnostic) {
		if (subtaskCount < 0) {
			throw new IllegalArgumentException("Subtask count cannot be negative");
		}
		String message = diagnostic == null || diagnostic.isBlank() ? "Compilation failed." : diagnostic.trim();
		return ofResults(java.util.Collections.nCopies(subtaskCount,
				SubtaskResult.failed(SubmissionVerdict.COMPILATION_ERROR, null, message)));
	}

	private static List<SubtaskResult> basicResults(List<Boolean> subtasks) {
		if (subtasks == null) {
			return List.of();
		}
		return subtasks.stream()
			.map(Objects::requireNonNull)
			.map(passed -> passed ? SubtaskResult.accepted()
					: SubtaskResult.failed(SubmissionVerdict.WRONG_ANSWER, null, "A test case failed."))
			.toList();
	}

}
