package org.xide.sockets.controllers.submit;

import org.xide.models.Problem;
import org.xide.models.enums.Lang;

public final class SubmitService {

	public static long getTimeLimit(Problem problem, Lang lang) {
		return problem.getTimes().get(lang).longValue();
	}

}
