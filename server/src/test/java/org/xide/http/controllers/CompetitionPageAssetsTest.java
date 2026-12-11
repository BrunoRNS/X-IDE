package org.xide.http.controllers;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/**
 * Tests that competition page assets (modal script and template) expose the expected
 * elements and behaviors.
 *
 * @since v1.0.0
 * @author LuisOtavio13
 */
class CompetitionPageAssetsTest {

	@Test
	void modalScriptSendsUtcIsoDates() throws IOException {
		String script = resource("/public/problems/modal.js");

		assertTrue(script.contains("new Date(startDate).toISOString()"));
		assertTrue(script.contains("new Date(endDate).toISOString()"));
	}

	@Test
	void modalScriptDeclaresTheEndCountdownTimer() throws IOException {
		String script = resource("/public/problems/modal.js");

		assertTrue(script.contains("let endCountdownTimer = null;"));
	}

	@Test
	void modalScriptDefinesTheCountdownLifecycle() throws IOException {
		String script = resource("/public/problems/modal.js");

		assertTrue(script.contains("function startCountdown()"));
		assertTrue(script.contains("function runCountdown("));
		assertTrue(script.contains("function runEndCountdown("));
		assertTrue(script.contains("function showCompetitionStarted()"));
		assertTrue(script.contains("function hideCountdown()"));
	}

	@Test
	void competitionTemplateExposesTheCountdownOverlayElements() throws IOException {
		String html = resource("/templates/competition.html");

		assertTrue(html.contains("id=\"countdownOverlay\""));
		assertTrue(html.contains("id=\"countdownLabel\""));
		assertTrue(html.contains("id=\"countdownValue\""));
		assertTrue(html.contains("id=\"countdownEnd\""));
	}

	@Test
	void competitionTemplateExposesTheXideImportModalAndScript() throws IOException {
		String html = resource("/templates/competition.html");
		String script = resource("/public/import-xide.js");

		assertTrue(html.contains("id=\"openXideImportButton\""));
		assertTrue(html.contains("id=\"xideImportModal\""));
		assertTrue(html.contains("name=\"balloon\""));
		assertTrue(html.contains("name=\"archive\""));
		assertTrue(script.contains("fetch('/competition/problems/import-xide'"));
	}

	private String resource(String path) throws IOException {
		try (InputStream stream = getClass().getResourceAsStream(path)) {
			assertNotNull(stream, path);
			return new String(stream.readAllBytes(), StandardCharsets.UTF_8);
		}
	}

}