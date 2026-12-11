package org.xide.problem.dto;

/**
 * Submission data displayed with a problem statement.
 *
 * @param userId submitting user's id
 * @param problemId problem id
 * @param state submission result
 * @param date submission date
 * @since v1.1.0
 * @author LuisOtavio13
 */
public record SubmissionDTO(Long userId, Long problemId, String state, String date) {

}
