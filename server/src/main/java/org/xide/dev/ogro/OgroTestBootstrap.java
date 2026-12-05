package org.xide.dev.ogro;

import java.sql.Connection;
import java.time.LocalDateTime;

import org.xide.states.CompetitionState;

/**
 * Loads the local Ogro exam fixture and starts its timer on the first successful login.
 *
 * @since v1.1.0
 * @author BrunoRNS
 */
public final class OgroTestBootstrap {

	private static OgroTestConfig activeConfig;

	private OgroTestBootstrap() {
	}

	public static synchronized void initialize(Connection connection) throws Exception {
		OgroTestConfig config = OgroTestConfig.fromEnvironment();
		if (!config.enabled()) {
			activeConfig = null;
			return;
		}
		OgroUserSeeder.seed(connection, config);
		OgroProblemSeeder.seed(connection, config);
		activeConfig = config;
		System.out.println("Ogro manual test fixture loaded.");
	}

	public static synchronized void startCompetitionAfterLogin() {
		startCompetitionAfterLogin(activeConfig);
	}

	static synchronized void startCompetitionAfterLogin(OgroTestConfig config) {
		if (config == null || !config.enabled() || CompetitionState.getStartDate() != null) {
			return;
		}
		// AI handoff: keep this fixture in exam mode; answer submission and AI evaluation
		// remain disabled.
		LocalDateTime start = LocalDateTime.now();
		CompetitionState.start(start, start.plusMinutes(config.durationMinutes()));
		CompetitionState.setItStarted(true);
		System.out.println("Ogro manual exam started after the first successful login.");
	}

}
