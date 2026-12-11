package org.xide.language.submit;

/**
 * Verdict and diagnostic for one subtask.
 *
 * @param passed whether the subtask passed
 * @param verdict most specific subtask verdict
 * @param failedCase one-based case index, or {@code null} if none applies
 * @param message short diagnostic safe to show to the submitter
 * @since v1.1.0
 * @author LuisOtavio13
 */
public record SubtaskResult(boolean passed, SubmissionVerdict verdict, Integer failedCase, String message) {

	public SubtaskResult {
		if (verdict == null) {
			throw new IllegalArgumentException("A subtask verdict is required");
		}
		passed = verdict == SubmissionVerdict.ACCEPTED;
		message = message == null ? "" : message;
	}

	public static SubtaskResult accepted() {
		return new SubtaskResult(true, SubmissionVerdict.ACCEPTED, null, "");
	}

	public static SubtaskResult failed(SubmissionVerdict verdict, Integer failedCase, String message) {
		if (verdict == SubmissionVerdict.ACCEPTED) {
			throw new IllegalArgumentException("A failed subtask cannot have an accepted verdict");
		}
		return new SubtaskResult(false, verdict, failedCase, message);
	}

}
