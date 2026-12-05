package org.xide.dev.ogro;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import org.junit.jupiter.api.Test;
import org.xide.models.enums.Lang;

/**
 * Tests default and explicit configuration for the Ogro manual exam fixture.
 *
 * @since v1.1.0
 * @author BrunoRNS
 */
class OgroTestConfigTest {

	@Test
	void suppliesTheRequestedFallbacksAndAllLanguages() {
		OgroTestConfig config = OgroTestConfig.from(Map.of());

		assertThat(config.enabled()).isFalse();
		assertThat(config.userName()).isEqualTo("default");
		assertThat(config.userEmail()).isEqualTo("default@xide.local");
		assertThat(config.userPassword()).isEqualTo("default");
		assertThat(config.durationMinutes()).isEqualTo(5);
		assertThat(config.languages()).containsExactlyInAnyOrder(Lang.values());
		assertThat(config.defaultTimeoutMs()).isEqualTo(5_000);
		assertThat(config.maxTimeoutMs()).isEqualTo(60_000);
	}

	@Test
	void parsesTheConfiguredExamSettingsAndLanguageSubset() {
		OgroTestConfig config = OgroTestConfig.from(Map.of("XIDE_OGRO_TEST_ENABLED", "true", "XIDE_OGRO_USER_NAME",
				"Ogro Tester", "XIDE_OGRO_USER_EMAIL", "ogro@example.test", "XIDE_OGRO_USER_PASSWORD", "configured",
				"XIDE_OGRO_DURATION_MINUTES", "12", "XIDE_OGRO_LANGUAGES", "C++, python,JS",
				"SUBMIT_DEFAULT_TIMEOUT_MS", "2000", "SUBMIT_MAX_TIMEOUT_MS", "12000"));

		assertThat(config.enabled()).isTrue();
		assertThat(config.userName()).isEqualTo("Ogro Tester");
		assertThat(config.userEmail()).isEqualTo("ogro@example.test");
		assertThat(config.userPassword()).isEqualTo("configured");
		assertThat(config.durationMinutes()).isEqualTo(12);
		assertThat(config.languages()).containsExactlyInAnyOrder(Lang.CPP, Lang.PYTHON, Lang.JAVASCRIPT);
		assertThat(config.defaultTimeoutMs()).isEqualTo(2000);
		assertThat(config.maxTimeoutMs()).isEqualTo(12000);
	}

	@Test
	void rejectsUnsupportedLanguagesAndNonPositiveExamSettings() {
		assertThatIllegalArgumentException()
			.isThrownBy(() -> OgroTestConfig.from(Map.of("XIDE_OGRO_LANGUAGES", "fortran")));
		assertThatIllegalArgumentException()
			.isThrownBy(() -> OgroTestConfig.from(Map.of("XIDE_OGRO_DURATION_MINUTES", "0")));
		assertThatIllegalArgumentException()
			.isThrownBy(() -> OgroTestConfig.from(Map.of("SUBMIT_DEFAULT_TIMEOUT_MS", "-1")));
	}

}
