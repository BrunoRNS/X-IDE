package org.xide.dev.ogro;

import java.nio.file.Files;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

import org.xide.config.SubmissionTimeouts;
import org.xide.models.Problem;
import org.xide.models.Soluction;
import org.xide.models.enums.BalloonColor;
import org.xide.models.enums.BigO;
import org.xide.models.enums.Lang;
import org.xide.repository.ProblemRepository;
import org.xide.states.CompetitionState;

/**
 * Idempotently loads the Ogro statement and its test cases into the local exam stack.
 *
 * @since v1.1.0
 * @author BrunoRNS
 */
final class OgroProblemSeeder {

	private static final String TITLE = "Ogro - OBI 2023";

	private OgroProblemSeeder() {
	}

	static void seed(Connection connection, OgroTestConfig config) throws Exception {
		if (!Files.isRegularFile(config.pdfPath()) || !Files.isReadable(config.pdfPath())) {
			throw new IllegalStateException("Ogro PDF is missing or unreadable: " + config.pdfPath());
		}
		Map<Lang, Double> limits = new EnumMap<>(Lang.class);
		config.languages()
			.forEach(language -> limits.put(language, (double) SubmissionTimeouts.resolve(language.toString(), null,
					null, config.defaultTimeoutMs(), config.maxTimeoutMs())));
		List<Soluction> examples = List.of(new Soluction("3\n2\n", "5", null), new Soluction("2\n5\n", "6", null));
		Long id = findExistingId(connection);
		if (id == null) {
			ProblemRepository.insertProblem(TITLE, BalloonColor.CYAN, BigO.N1, config.pdfPath(), null, limits,
					List.of(), examples);
		}
		else {
			ProblemRepository.updateProblem(id, TITLE, BalloonColor.CYAN, BigO.N1, config.pdfPath(), null, limits,
					List.of(), examples);
		}
		Problem problem = ProblemRepository.selectProblemById(id == null ? findExistingId(connection) : id);
		CompetitionState.setProblems(List.of(problem));
	}

	private static Long findExistingId(Connection connection) throws Exception {
		try (PreparedStatement statement = connection
			.prepareStatement("SELECT id FROM problem WHERE title = ? LIMIT 1")) {
			statement.setString(1, TITLE);
			try (ResultSet results = statement.executeQuery()) {
				return results.next() ? results.getLong("id") : null;
			}
		}
	}

}
