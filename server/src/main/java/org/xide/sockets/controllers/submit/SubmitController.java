package org.xide.sockets.controllers.submit;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.logging.Level;
import java.util.logging.Logger;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import jakarta.websocket.Session;
import org.xide.config.SubmissionTimeouts;
import org.xide.ia.CodeValidatorService;
import org.xide.models.Problem;
import org.xide.models.Soluction;
import org.xide.models.User;
import org.xide.models.enums.BigO;
import org.xide.models.enums.Lang;
import org.xide.models.enums.SubmissionState;
import org.xide.protocol.SocketMessage;
import org.xide.repository.ProblemRepository;
import org.xide.repository.SubmissionRepository;
import org.xide.sockets.ClientSessions;
import org.xide.sockets.SandboxRequests;
import org.xide.sockets.SubmitWorkers;
import org.xide.sockets.annotations.WebSocketController;
import org.xide.sockets.annotations.WebSocketRoute;
import org.xide.utils.EnvRead;

/**
 * Student-facing route that executes, persists, and optionally reviews submissions.
 *
 * <p>
 * The worker correlates every response by the request id, so concurrent submissions do
 * not need a server-side execution lock. The wait is derived from the request limits:
 * compilation grace plus the timeout of every subtask case, bounded by
 * {@link SandboxRequests#MAX_WAIT_MS}.
 *
 * @since v1.1.0
 * @author BrunoRNS
 */
@WebSocketController
public final class SubmitController {

	private static final Logger LOGGER = Logger.getLogger(SubmitController.class.getName());

	/**
	 * Executes and records a {@code /submit} request. The payload must include
	 * {@code problemId}, {@code language}, and {@code code} in addition to the worker
	 * request fields.
	 * @param request request frame
	 * @param session authenticated student session
	 * @return the worker verdict, persisted submission id, and optional AI review
	 */
	@WebSocketRoute(value = "/submit", protectedRoute = true)
	public SubmitResponse submit(SocketMessage request, Session session) {
		JsonNode payload = SandboxRequests.requirePayload(request, "/submit");
		User user = ClientSessions.getUser(session);

		if (user == null || user.getId() == null) {
			throw new IllegalArgumentException("A logged-in student is required to submit code");
		}

		long problemId = requiredPositiveLong(payload, "problemId");
		String code = requiredText(payload, "code");
		Lang language = Lang.fromDatabase(requiredText(payload, "language"));

		try {
			Problem problem = ProblemRepository.selectProblemById(problemId);
			if (problem == null) {
				throw new IllegalArgumentException("Problem not found: " + problemId);
			}

			JsonNode workerPayload = buildWorkerPayload(payload, problem, language, code);
			JsonNode result = SubmitWorkers.request("/submit", workerPayload, submitWait(workerPayload)).payload();
			if (result == null || !result.isObject() || !result.path("passed").isBoolean()
					|| !result.path("subtasks").isArray()) {
				throw new IllegalStateException("Submit worker returned an invalid result");
			}
			boolean passed = result.path("passed").booleanValue();
			List<Boolean> subtasks = readSubtasks(result.path("subtasks"));
			Path sourceFile = storeCode(user, problem, language, code);
			long submissionId;
			try {
				submissionId = SubmissionRepository.insertSubmission(user.getId(), problem.getId(), sourceFile,
						passed ? SubmissionState.ACCEPTED : SubmissionState.WA);
			}
			catch (Exception error) {
				try {
					Files.deleteIfExists(sourceFile);
				}
				catch (IOException cleanupError) {
					error.addSuppressed(cleanupError);
				}
				throw error;
			}

			Boolean codeReviewPassed = null;
			String codeReviewError = null;
			if (passed) {
				try {
					codeReviewPassed = new CodeValidatorService().validateCode(code, language.toString(),
							problem.getRestriction(), problem.getExamples(), complexityName(problem.getBigO()));
				}
				catch (JsonProcessingException | RuntimeException error) {
					LOGGER.log(Level.WARNING, "AI code review failed for submission " + submissionId, error);
					codeReviewError = "Code review is temporarily unavailable.";
				}
			}
			return new SubmitResponse(subtasks, passed, submissionId, codeReviewPassed, codeReviewError);
		}
		catch (IllegalArgumentException | IllegalStateException error) {
			throw error;
		}
		catch (Exception error) {
			throw new IllegalStateException("Could not save or review the submission", error);
		}
	}

	/**
	 * Builds the worker payload from the database problem definition. The test cases
	 * (subtasks/cases) and the per-language time limit come from the stored problem, not
	 * from the client request.
	 */
	private static JsonNode buildWorkerPayload(JsonNode request, Problem problem, Lang language, String code) {
		List<Soluction> solutions = problem.getSoluctions();
		if (solutions == null || solutions.isEmpty()) {
			throw new IllegalArgumentException("Problem " + problem.getId() + " has no test cases configured");
		}

		ObjectMapper mapper = new ObjectMapper();
		ObjectNode payload = mapper.createObjectNode();
		payload.put("language", language.toString());
		payload.put("code", code);
		JsonNode fileName = request.get("fileName");
		if (fileName != null && fileName.isTextual()) {
			payload.put("fileName", fileName.asText());
		}

		long timeoutMs = resolveProblemTimeoutMs(problem, language, request);
		payload.put("timeoutMs", timeoutMs);

		ArrayNode cases = mapper.createArrayNode();
		for (Soluction solution : solutions) {
			ObjectNode testCase = mapper.createObjectNode();
			testCase.put("input", solution.getIn() == null ? "" : solution.getIn());
			testCase.put("expectedOutput", solution.getOut() == null ? "" : solution.getOut());
			cases.add(testCase);
		}

		ObjectNode subtask = mapper.createObjectNode();
		subtask.put("timeoutMs", timeoutMs);
		subtask.set("cases", cases);

		ArrayNode subtasks = mapper.createArrayNode();
		subtasks.add(subtask);
		payload.set("subtasks", subtasks);
		return payload;
	}

	private static long resolveProblemTimeoutMs(Problem problem, Lang language, JsonNode request) {
		Double configured = null;
		if (problem.getTimes() != null) {
			configured = problem.getTimes().get(language);
		}
		Long requested = requestTimeout(request);
		if (configured != null && configured > 0) {
			// problem_times stores the per-language limit (seconds in legacy data is
			// unlikely;
			// values are treated as milliseconds when large, seconds when small).
			long fromDb = configured >= 1000 ? Math.round(configured) : Math.round(configured * 1000);
			return SubmissionTimeouts.resolve(language.toString(), null, fromDb);
		}
		return SubmissionTimeouts.resolve(language.toString(), request.path("fileName").asText(null), requested);
	}

	private static Path storeCode(User user, Problem problem, Lang language, String code) throws IOException {
		String configuredDirectory = EnvRead.get("SUBMISSION_DIR");
		Path root = configuredDirectory == null || configuredDirectory.isBlank() ? Path.of("data", "submissions")
				: Path.of(configuredDirectory);
		Path directory = root.resolve(user.getId().toString()).resolve(problem.getId().toString());
		Files.createDirectories(directory);
		Path sourceFile = directory.resolve(UUID.randomUUID() + extension(language)).toAbsolutePath().normalize();
		Files.writeString(sourceFile, code, StandardCharsets.UTF_8, StandardOpenOption.CREATE_NEW,
				StandardOpenOption.WRITE);
		return sourceFile;
	}

	private static String extension(Lang language) {
		return switch (language) {
			case PYTHON -> ".py";
			case KOTLIN -> ".kt";
			case JAVA -> ".java";
			case CPP -> ".cpp";
			case C -> ".c";
			case RUST -> ".rs";
			case GO -> ".go";
			case GROOVY -> ".groovy";
			case JAVASCRIPT -> ".js";
		};
	}

	private static String complexityName(BigO complexity) {
		if (complexity == null) {
			return null;
		}
		return switch (complexity) {
			case N1 -> "O(1)";
			case LOGN -> "O(log n)";
			case N -> "O(n)";
			case NLOGN -> "O(n log n)";
			case Ne2 -> "O(n^2)";
			case Ne3 -> "O(n^3)";
		};
	}

	private static long requiredPositiveLong(JsonNode payload, String field) {
		JsonNode value = payload.get(field);
		if (value == null || !value.canConvertToLong() || value.longValue() <= 0) {
			throw new IllegalArgumentException("Missing or invalid " + field + " for /submit");
		}
		return value.longValue();
	}

	private static String requiredText(JsonNode payload, String field) {
		JsonNode value = payload.get(field);
		if (value == null || !value.isTextual()) {
			throw new IllegalArgumentException("Missing or invalid " + field + " for /submit");
		}
		return value.textValue();
	}

	private static List<Boolean> readSubtasks(JsonNode values) {
		List<Boolean> subtasks = new ArrayList<>(values.size());
		for (JsonNode value : values) {
			if (!value.isBoolean()) {
				throw new IllegalStateException("Submit worker returned an invalid subtask result");
			}
			subtasks.add(value.booleanValue());
		}
		return subtasks;
	}

	public record SubmitResponse(List<Boolean> subtasks, boolean passed, long submissionId, Boolean codeReviewPassed,
			String codeReviewError) {
		public SubmitResponse {
			subtasks = List.copyOf(subtasks);
		}
	}

	private static long submitWait(JsonNode payload) {
		String language = payload.path("language").asText(null);
		String fileName = payload.path("fileName").asText(null);
		Long requestedDefault = requestTimeout(payload);
		long defaultTimeout = SubmissionTimeouts.resolve(language, fileName, requestedDefault);
		long total = SandboxRequests.COMPILE_GRACE_MS;
		for (JsonNode subtask : payload.path("subtasks")) {
			long timeout = SubmissionTimeouts.resolveRequestedTimeout(requestTimeout(subtask), defaultTimeout);
			int cases = Math.max(1, subtask.path("cases").size());
			total += timeout * cases;
		}
		return SandboxRequests.bounded(total);
	}

	private static Long requestTimeout(JsonNode request) {
		JsonNode timeout = request.get("timeoutMs");
		return timeout != null && timeout.isNumber() ? timeout.longValue() : null;
	}

}
