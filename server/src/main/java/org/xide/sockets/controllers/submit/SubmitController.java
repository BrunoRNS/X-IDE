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
 * not need a server-side execution lock. The server wait is a separate response watchdog:
 * compilation grace plus each subtask's execution budget, bounded by
 * {@link SandboxRequests#MAX_WAIT_MS}. The worker enforces each subtask budget locally,
 * independent of network and queue time.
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
			boolean allSubtasksPassed = !subtasks.isEmpty() && subtasks.stream().allMatch(Boolean::booleanValue);
			if (passed != allSubtasksPassed) {
				throw new IllegalStateException("Submit worker returned an inconsistent overall verdict");
			}
			List<SubmissionSubtaskResult> subtaskResults = readSubtaskResults(result.path("subtaskResults"), subtasks);
			String verdict = overallVerdict(subtaskResults, passed);
			SubmissionState state = submissionState(verdict);
			Path sourceFile = storeCode(user, problem, language, code);
			long submissionId;
			try {
				submissionId = SubmissionRepository.insertSubmission(user.getId(), problem.getId(), sourceFile, state);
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
			return new SubmitResponse(subtasks, passed, submissionId, codeReviewPassed, codeReviewError, verdict,
					subtaskResults);
		}
		catch (IllegalArgumentException | IllegalStateException error) {
			throw error;
		}
		catch (Exception error) {
			LOGGER.log(Level.SEVERE,
					"Could not save or review submission for user " + user.getId() + " and problem " + problemId,
					error);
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

		long timeoutMs = SubmitService.getTimeLimit(problem, language);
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
			case CSHARP -> ".cs";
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

	private static List<SubmissionSubtaskResult> readSubtaskResults(JsonNode values, List<Boolean> subtasks) {
		if (!values.isArray()) {
			return subtasks.stream()
				.map(passed -> new SubmissionSubtaskResult(passed, passed ? "ACCEPTED" : "WRONG_ANSWER", null,
						passed ? "" : "A test case failed."))
				.toList();
		}
		if (values.size() != subtasks.size()) {
			throw new IllegalStateException("Submit worker returned mismatched subtask details");
		}
		List<SubmissionSubtaskResult> results = new ArrayList<>(values.size());
		for (int index = 0; index < values.size(); index++) {
			JsonNode value = values.get(index);
			if (!value.isObject()) {
				throw new IllegalStateException("Submit worker returned invalid subtask details");
			}
			JsonNode verdict = value.get("verdict");
			JsonNode passed = value.get("passed");
			JsonNode failedCase = value.get("failedCase");
			JsonNode message = value.get("message");
			if (verdict == null || !verdict.isTextual() || passed == null || !passed.isBoolean()
					|| passed.booleanValue() != subtasks.get(index)
					|| (failedCase != null && !failedCase.isNull()
							&& (!failedCase.canConvertToInt() || failedCase.intValue() <= 0))
					|| (message != null && !message.isNull() && !message.isTextual())) {
				throw new IllegalStateException("Submit worker returned invalid subtask details");
			}
			Integer caseNumber = failedCase == null || failedCase.isNull() ? null : failedCase.intValue();
			String diagnostic = message == null || message.isNull() ? "" : message.textValue();
			results
				.add(new SubmissionSubtaskResult(passed.booleanValue(), verdict.textValue(), caseNumber, diagnostic));
		}
		return List.copyOf(results);
	}

	private static String overallVerdict(List<SubmissionSubtaskResult> subtasks, boolean passed) {
		if (passed) {
			return "ACCEPTED";
		}
		return subtasks.stream()
			.filter(subtask -> !subtask.passed())
			.map(SubmissionSubtaskResult::verdict)
			.findFirst()
			.orElse("WRONG_ANSWER");
	}

	private static SubmissionState submissionState(String verdict) {
		return switch (verdict) {
			case "ACCEPTED" -> SubmissionState.ACCEPTED;
			case "TIME_LIMIT_EXCEEDED" -> SubmissionState.TIME_LIMITE_EXCEEDED;
			case "MEMORY_LIMIT_EXCEEDED" -> SubmissionState.MEMORY_EXCEEDED;
			case "COMPILATION_ERROR" -> SubmissionState.COMPILATION_ERROR;
			case "RUNTIME_ERROR" -> SubmissionState.RUNTIME_ERROR;
			case "OUTPUT_LIMIT_EXCEEDED" -> SubmissionState.OUTPUT_LIMIT_EXCEEDED;
			case "WRONG_ANSWER" -> SubmissionState.WA;
			default -> throw new IllegalStateException("Submit worker returned unknown verdict: " + verdict);
		};
	}

	public record SubmissionSubtaskResult(boolean passed, String verdict, Integer failedCase, String message) {
	}

	public record SubmitResponse(List<Boolean> subtasks, boolean passed, long submissionId, Boolean codeReviewPassed,
			String codeReviewError, String verdict, List<SubmissionSubtaskResult> subtaskResults) {
		public SubmitResponse {
			subtasks = List.copyOf(subtasks);
			subtaskResults = List.copyOf(subtaskResults);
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
			total += timeout;
		}
		return SandboxRequests.bounded(total);
	}

	private static Long requestTimeout(JsonNode request) {
		JsonNode timeout = request.get("timeoutMs");
		return timeout != null && timeout.isNumber() ? timeout.longValue() : null;
	}

}
