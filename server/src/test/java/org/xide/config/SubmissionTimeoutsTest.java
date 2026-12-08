package org.xide.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import org.junit.jupiter.api.Test;

/**
 * Verifies server waits use the worker's per-language fallback and configured cap.
 *
 * @since v1.1.0
 * @author BrunoRNS
 */
class SubmissionTimeoutsTest {

	@Test
	void resolvesTheSameLanguageDefaultsAsTheWorker() {
		assertThat(SubmissionTimeouts.resolve("java", null, null, 5_000, 60_000)).isEqualTo(10_000);
		assertThat(SubmissionTimeouts.resolve("kotlin", null, null, 5_000, 60_000)).isEqualTo(20_000);
		assertThat(SubmissionTimeouts.resolve("c", null, null, 5_000, 60_000)).isEqualTo(5_000);
		assertThat(SubmissionTimeouts.resolve(null, "main.py", null, 5_000, 60_000)).isEqualTo(10_000);
	}

	@Test
	void honorsExplicitTimeoutsAndClampsThemLikeTheWorker() {
		assertThat(SubmissionTimeouts.resolve("java", null, 3_000L, 5_000, 60_000)).isEqualTo(3_000);
		assertThat(SubmissionTimeouts.resolve("java", null, 0L, 5_000, 60_000)).isEqualTo(10_000);
		assertThat(SubmissionTimeouts.resolve("java", null, 90_000L, 5_000, 60_000)).isEqualTo(60_000);
		assertThatIllegalArgumentException().isThrownBy(() -> SubmissionTimeouts.resolve("java", null, null, 5_000, 0));
	}

	@Test
	void usesTheSubtaskDefaultWithoutScalingItTwice() {
		assertThat(SubmissionTimeouts.resolveRequestedTimeout(null, 10_000)).isEqualTo(10_000);
		assertThat(SubmissionTimeouts.resolveRequestedTimeout(3_000L, 10_000)).isEqualTo(3_000);
		assertThat(SubmissionTimeouts.resolveRequestedTimeout(90_000L, 10_000)).isEqualTo(60_000);
	}

}
