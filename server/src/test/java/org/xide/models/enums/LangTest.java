package org.xide.models.enums;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class LangTest {

	@Test
	void resolvesPythonWorkerIdFromDatabaseAndSubmitPayloads() {
		assertThat(Lang.fromDatabase("python3")).isEqualTo(Lang.PYTHON);
		assertThat(Lang.fromDatabase("python")).isEqualTo(Lang.PYTHON);
	}

}
