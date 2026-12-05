package org.xide.dev.ogro;

import java.time.LocalDateTime;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.xide.states.CompetitionState;

/**
 * Verifies the configured exam clock starts once, only for the enabled fixture.
 *
 * @since v1.1.0
 * @author BrunoRNS
 */
class OgroTestBootstrapTest {

	@AfterEach
	@BeforeEach
	void resetCompetitionState() {
		CompetitionState.stop();
		CompetitionState.setStartDate(null);
		CompetitionState.setEndDate(null);
		CompetitionState.setItStarted(false);
	}

	@Test
	void startsTheExamClockOnceUsingTheConfiguredDuration() {
		OgroTestConfig config = OgroTestConfig
			.from(Map.of("XIDE_OGRO_TEST_ENABLED", "true", "XIDE_OGRO_DURATION_MINUTES", "5"));

		OgroTestBootstrap.startCompetitionAfterLogin(config);
		LocalDateTime started = CompetitionState.getStartDate();
		LocalDateTime ends = CompetitionState.getEndDate();
		OgroTestBootstrap.startCompetitionAfterLogin(
				OgroTestConfig.from(Map.of("XIDE_OGRO_TEST_ENABLED", "true", "XIDE_OGRO_DURATION_MINUTES", "12")));

		assertThat(started).isNotNull();
		assertThat(ends).isEqualTo(started.plusMinutes(5));
		assertThat(CompetitionState.getStartDate()).isEqualTo(started);
		assertThat(CompetitionState.getEndDate()).isEqualTo(ends);
		assertThat(CompetitionState.isItStarted()).isTrue();
	}

	@Test
	void doesNotStartWhenTheFixtureIsDisabled() {
		OgroTestBootstrap.startCompetitionAfterLogin(OgroTestConfig.from(Map.of()));

		assertThat(CompetitionState.getStartDate()).isNull();
		assertThat(CompetitionState.isItStarted()).isFalse();
	}

}
