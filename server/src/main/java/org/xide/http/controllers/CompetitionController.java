package org.xide.http.controllers;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.logging.Level;
import java.util.logging.Logger;

import io.javalin.http.Context;
import org.xide.http.service.CompetitionService;
import org.xide.http.service.XideProblemImporter;
import org.xide.models.Problem;
import org.xide.models.enums.BalloonColor;
import org.xide.repository.ProblemRepository;
import org.xide.states.CompetitionState;

/**
 * HTTP controller for competitions. Renders the competition page, starts a competition
 * with a time window and problem list ({@link org.xide.http.service.CompetitionService}),
 * streams a competition problem PDF on demand, and stops it
 * ({@link org.xide.states.CompetitionState}).
 *
 * @since v1.0.0
 * @author LuisOtavio13
 */
public class CompetitionController {

	private static final Logger LOGGER = Logger.getLogger(CompetitionController.class.getName());

	/**
	 * Request body for starting a competition: ISO start/end dates and the list of
	 * problem ids.
	 *
	 * @since v1.0.0
	 * @author LuisOtavio13
	 */
	public static record CompetitionRequest(String startDate, String endDate, List<Long> problemIds) {
	}

	public static void index(Context ctx) {
		Map<String, Object> map = Map.of("status", CompetitionState.isItStarted());
		ctx.render("templates/competition.html", map);
	}

	public static void start(Context ctx) {
		CompetitionRequest request = ctx.bodyAsClass(CompetitionRequest.class);
		LocalDateTime startDate;
		LocalDateTime endDate;
		try {
			startDate = java.time.OffsetDateTime.parse(request.startDate()).toLocalDateTime();
			endDate = java.time.OffsetDateTime.parse(request.endDate()).toLocalDateTime();
		}
		catch (java.time.format.DateTimeParseException e) {
			ctx.status(400).json(Map.of("error", "Invalid start or end date."));
			return;
		}
		List<Problem> problems = new ArrayList<>();
		List<Long> problemIds = request.problemIds() == null ? List.of() : request.problemIds();

		for (Long id : problemIds) {
			try {
				problems.add(ProblemRepository.selectProblemById(id));
			}
			catch (Exception e) {
				LOGGER.log(Level.WARNING, "Problem by id {0} not found.", id);
				ctx.status(404).json(Map.of("error", "Problem by id " + id));
				return;
			}
		}
		CompetitionState.setProblems(problems);
		CompetitionService.start(endDate, startDate);
		ctx.json(Map.of("status", "started", "startDate", startDate.toString(), "endDate", endDate.toString()));
	}

	public static void importXideProblem(Context ctx) {
		BalloonColor balloon;
		try {
			balloon = BalloonColor.valueOf(ctx.formParam("balloon").trim().toUpperCase(Locale.ROOT));
		}
		catch (IllegalArgumentException | NullPointerException e) {
			ctx.status(400).json(Map.of("error", "Choose a valid balloon color."));
			return;
		}

		try {
			Problem problem = XideProblemImporter.importProblem(ctx.uploadedFile("archive"), balloon);
			ctx.status(201).json(Map.of("id", problem.getId(), "title", problem.getTitle()));
		}
		catch (IllegalArgumentException e) {
			ctx.status(400).json(Map.of("error", e.getMessage()));
		}
		catch (Exception e) {
			LOGGER.log(Level.SEVERE, "Could not import X-IDE problem archive", e);
			ctx.status(500).json(Map.of("error", "Could not import the .xide problem."));
		}
	}

	public static void problemPdf(Context ctx) {
		if (!CompetitionState.isItStarted()) {
			ctx.status(404).json(Map.of("error", "PDF not found"));
			return;
		}

		Long id;
		try {
			id = Long.valueOf(ctx.pathParam("id"));
			if (id <= 0) {
				ctx.status(400).json(Map.of("error", "Invalid problem ID"));
				return;
			}
		}
		catch (NumberFormatException e) {
			ctx.status(400).json(Map.of("error", "Invalid problem ID"));
			return;
		}

		Problem problem = CompetitionState.getProblems()
			.stream()
			.filter(candidate -> id.equals(candidate.getId()))
			.findFirst()
			.orElse(null);

		if (problem == null || problem.getPdf() == null) {
			ctx.status(404).json(Map.of("error", "PDF not found"));
			return;
		}

		Path pdfPath = problem.getPdf();

		if (!Files.isRegularFile(pdfPath) || !Files.isReadable(pdfPath)) {
			ctx.status(404).json(Map.of("error", "PDF file not found"));
			return;
		}

		try {
			ctx.contentType("application/pdf");
			ctx.header("Content-Disposition", "inline; filename=\"problem-" + id + ".pdf\"");
			ctx.header("Cache-Control", "private, max-age=300");
			ctx.header("Content-Length", Long.toString(Files.size(pdfPath)));
			ctx.result(Files.newInputStream(pdfPath));
		}
		catch (IOException e) {
			LOGGER.log(Level.SEVERE, "Could not retrieve PDF " + id, e);
			ctx.status(500).json(Map.of("error", "Could not retrieve PDF"));
		}
	}

	public static void stop(Context ctx) {
		CompetitionState.stop();
	}

}
