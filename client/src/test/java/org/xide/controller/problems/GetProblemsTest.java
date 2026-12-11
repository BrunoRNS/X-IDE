package org.xide.controller.problems;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.fasterxml.jackson.databind.node.LongNode;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.xide.problem.dto.ProblemDTO;
import org.xide.problem.dto.SubmissionDTO;
import org.xide.problem.service.CompetitionService;
import org.xide.problem.service.ProblemService;
import org.xide.protocol.SocketMessage;
import org.xide.protocol.SocketMessageCodec;
import org.xide.sockets.annotations.WebSocketRouter;

/**
 * Unit tests for {@link GetProblems} binding of the scalar countdown payload.
 *
 * @since v1.0.0
 * @author LuisOtavio13
 */
class GetProblemsTest {

	@AfterEach
	@SuppressWarnings("unused")
	void resetState() {
		CompetitionService.clear();
		ProblemService.clear();
	}

	@Test
	void bindsScalarPayloadAndUpdatesCompetitionService() {
		WebSocketRouter router = new WebSocketRouter();
		router.register(new GetProblems());

		router.dispatch(SocketMessage.response("/competition/time-to-start", LongNode.valueOf(90)));

		assertEquals(90, CompetitionService.getCompetitionTime());
	}

	@Test
	void bindsProblemListAndUpdatesProblems() {
		WebSocketRouter router = new WebSocketRouter();
		router.register(new GetProblems());

		ProblemDTO[] problems = { new ProblemDTO(1L, "Sum"), new ProblemDTO(2L, "Shortest Path") };
		router.dispatch(SocketMessage.response("/competition/problem/list", SocketMessageCodec.toJsonNode(problems)));

		assertEquals(List.of(new ProblemDTO(1L, "Sum"), new ProblemDTO(2L, "Shortest Path")),
				ProblemService.getProblems());
	}

	@Test
	void bindsSubmissionListAndUpdatesSubmissions() {
		WebSocketRouter router = new WebSocketRouter();
		router.register(new GetProblems());

		SubmissionDTO[] submissions = { new SubmissionDTO(7L, 1L, "accepted", "2026-12-10T12:00:00") };
		router.dispatch(SocketMessage.response("/problem/submission/me", SocketMessageCodec.toJsonNode(submissions)));

		assertEquals(List.of(submissions), ProblemService.getSubmissions());
	}

	@Test
	void clearsCompetitionStateThroughItsOwningServices() {
		CompetitionService.setCompetitionTime(90);
		CompetitionService.setCompetitionEndTime(180);
		ProblemService.setProblems(List.of(new ProblemDTO(1L, "Sum")));
		ProblemService.setSubmissions(List.of(new SubmissionDTO(7L, 1L, "accepted", "2026-12-10T12:00:00")));

		CompetitionService.clear();
		ProblemService.clear();

		assertEquals(-1, CompetitionService.getCompetitionTime());
		assertEquals(-1, CompetitionService.getCompetitionEndTime());
		assertEquals(List.of(), ProblemService.getProblems());
		assertEquals(List.of(), ProblemService.getSubmissions());
	}

}
