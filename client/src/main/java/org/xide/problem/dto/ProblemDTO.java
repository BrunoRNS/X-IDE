package org.xide.problem.dto;

/**
 * Lightweight problem descriptor shown in the problems tab. The PDF is downloaded on
 * demand from {@code GET /competition/problems/{id}/pdf}.
 *
 * @param id problem id
 * @param title problem title
 * @since v1.1.0
 * @author LuisOtavio13
 */
public record ProblemDTO(Long id, String title) {

}
