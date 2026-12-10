package org.xide.sockets.controllers.submit;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;

import org.junit.jupiter.api.Test;
import org.xide.models.Problem;
import org.xide.models.enums.Lang;

class SubmitServiceTest {

	@Test
	void usesConfiguredTimeLimitForLanguage() {
		Problem problem = new Problem();
		problem.setTimes(Map.of(Lang.JAVA, 3_000.0));

		assertThat(SubmitService.getTimeLimit(problem, Lang.JAVA)).isEqualTo(3_000);
	}

	@Test
	void usesWorkerDefaultWhenLanguageHasNoConfiguredTimeLimit() {
		Problem problem = new Problem();
		problem.setTimes(Map.of(Lang.PYTHON, 2_000.0));

		assertThat(SubmitService.getTimeLimit(problem, Lang.JAVA)).isEqualTo(10_000);
	}

	@Test
	void usesWorkerDefaultWhenProblemHasNoTimeLimits() {
		Problem problem = new Problem();

		assertThat(SubmitService.getTimeLimit(problem, Lang.KOTLIN)).isEqualTo(20_000);
	}

}
