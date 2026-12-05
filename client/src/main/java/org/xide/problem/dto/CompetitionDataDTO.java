package org.xide.problem.dto;

import org.xide.editor.dto.AllowedLanguageDTO;

/**
 * Problem summaries and permitted source languages for the active competition.
 *
 * @param problems problem summaries
 * @param allowedLanguages permitted source languages
 * @since v1.1.0
 * @author BrunoRNS
 */
public record CompetitionDataDTO(ProblemDTO[] problems, AllowedLanguageDTO[] allowedLanguages) {
}
