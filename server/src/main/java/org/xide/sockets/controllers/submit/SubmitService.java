package org.xide.sockets.controllers.submit;

import org.xide.config.SubmissionTimeouts;
import org.xide.models.Problem;
import org.xide.models.enums.Lang;

public final class SubmitService {

	public static long getTimeLimit(Problem problem, Lang lang) {
		if (problem.getTimes() == null) {
			return SubmissionTimeouts.resolve(lang.toString(), null, null);
		}
		Double timeLimit = problem.getTimes().get(lang);
		return timeLimit == null ? SubmissionTimeouts.resolve(lang.toString(), null, null) : timeLimit.longValue();
	}

}
