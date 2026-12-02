package org.xide.controller.problems;

import org.xide.problem.service.CompetitionService;
import org.xide.sockets.annotations.SocketBody;
import org.xide.sockets.annotations.WebSocketController;
import org.xide.sockets.annotations.WebSocketRoute;

/**
 * Client-side controller receiving the competition countdown from the server.
 *
 * @since v1.0.0
 * @author LuisOtavio13
 */
@WebSocketController
public class GetProblems {

	@WebSocketRoute("/competition/time-to-start")
	public void timeToStart(@SocketBody long time) {
		CompetitionService.setCompetitionTime(time);
	}

	@WebSocketRoute("/competition/time-to-end")
	public void timeToEnd(@SocketBody long time) {
		CompetitionService.setCompetitionEndTime(time);
	}

}
