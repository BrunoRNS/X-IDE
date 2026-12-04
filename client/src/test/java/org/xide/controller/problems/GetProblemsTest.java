package org.xide.controller.problems;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.fasterxml.jackson.databind.node.LongNode;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.xide.problem.dto.ProblemDTO;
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
		CompetitionService.setCompetitionTime(-1);
		ProblemService.setProblems(List.of());
	}

	@Test
	void bindsScalarPayloadAndUpdatesCompetitionService() {
		WebSocketRouter router = new WebSocketRouter();
		router.register(new GetProblems());

		router.dispatch(SocketMessage.response("/competition/time-to-start", LongNode.valueOf(90)));

		assertEquals(90, CompetitionService.getCompetitionTime());
	}

	@Test
	void bindsProblemArrayAndUpdatesProblemService() {
		WebSocketRouter router = new WebSocketRouter();
		router.register(new GetProblems());

		ProblemDTO[] problems = { new ProblemDTO(1L, "Sum"), new ProblemDTO(2L, "Shortest Path") };
		router.dispatch(SocketMessage.response("/competition/problem/list", SocketMessageCodec.toJsonNode(problems)));

		assertEquals(List.of(new ProblemDTO(1L, "Sum"), new ProblemDTO(2L, "Shortest Path")),
				ProblemService.getProblems());
	}

}
