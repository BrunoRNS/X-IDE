package org.xide.editor.dto;

/**
 * A source language permitted by the active competition.
 *
 * @param id stable language id supplied by the server
 * @param displayName human-readable language name
 * @param fileExtension source file extension
 * @since v1.1.0
 * @author BrunoRNS
 */
public record AllowedLanguageDTO(String id, String displayName, String fileExtension) {
}
