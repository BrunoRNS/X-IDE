package org.xide.controller.problems;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.fasterxml.jackson.databind.node.LongNode;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.xide.problem.service.CompetitionService;
import org.xide.protocol.SocketMessage;
import org.xide.sockets.annotations.WebSocketRouter;

/**
 * Unit tests for {@link GetProblems} binding of the scalar countdown payload.
 *
 * @since v1.0.0
 * @author LuisOtavio13
 */
class GetProblemsTest {

	@AfterEach
	void resetCompetitionTime() {
		CompetitionService.setCompetitionTime(-1);
	}

	@Test
	void bindsScalarPayloadAndUpdatesCompetitionService() {
		WebSocketRouter router = new WebSocketRouter();
		router.register(new GetProblems());

		router.dispatch(SocketMessage.response("/competition/time-to-start", LongNode.valueOf(90)));

		assertEquals(90, CompetitionService.getCompetitionTime());
	}

}
