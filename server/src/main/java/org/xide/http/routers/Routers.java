package org.xide.http.routers;

import io.javalin.config.JavalinConfig;
import org.xide.http.controllers.ClassController;
import org.xide.http.controllers.CompetitionController;
import org.xide.http.controllers.HelloController;
import org.xide.http.controllers.ProblemsController;
import org.xide.http.controllers.StudentsController;

/**
 * Registers all HTTP routes of the server on a Javalin configuration, mapping paths to
 * controller handlers.
 *
 * @since v1.0.0
 * @author LuisOtavio13
 */
public class Routers {

	public static void register(JavalinConfig config) {
		config.routes.get("/", (cx) -> {
			HelloController.index(cx);
		});
		config.routes.get("/students", (cx) -> {
			StudentsController.index(cx);
		});
		config.routes.get("/pdf-users", (cx) -> {
			StudentsController.loadPdf(cx);
		});
		config.routes.post("/students/register", (cx) -> {
			StudentsController.register(cx);
		});

		config.routes.delete("/students/delete/<id>", (ctx) -> {
			StudentsController.deleteUser(ctx);
		});

		config.routes.put("/students/update/<id>", (ctx) -> {
			StudentsController.updateUser(ctx);
		});

		config.routes.get("/classroom", (ctx) -> {
			ClassController.page(ctx);
		});

		config.routes.get("/class", (ctx) -> {
			ClassController.list(ctx);
		});

		config.routes.get("/class/{id}", (ctx) -> {
			ClassController.show(ctx);
		});

		config.routes.post("/class/{id}", (ctx) -> {
			ClassController.index(ctx);
		});

		config.routes.get("/competition", (ctx) -> {
			CompetitionController.index(ctx);
		});

		config.routes.post("/problens/new", (ctx) -> {
			ProblemsController.registerNewProblem(ctx);
		});

		config.routes.put("/problems/{id}", (ctx) -> {
			ProblemsController.updateProblem(ctx);
		});

		config.routes.get("/problens/all", (ctx) -> {
			ProblemsController.getAllProblem(ctx);
		});

		config.routes.post("/problens/id", (ctx) -> {
			ProblemsController.getProblemById(ctx);
		});

		config.routes.get("/problems/{id}/pdf", (ctx) -> {
			ProblemsController.getProblemPdf(ctx);
		});

		config.routes.delete("/problems/delete/{id}", (ctx) -> {
			ProblemsController.deleteProblemById(ctx);
		});

		config.routes.get("/competition/problems/{id}/pdf", (ctx) -> {
			CompetitionController.problemPdf(ctx);
		});

		config.routes.post("/competition/problems/import-xide", (ctx) -> {
			CompetitionController.importXideProblem(ctx);
		});

		config.routes.post("/competition/start", (ctx) -> {
			CompetitionController.start(ctx);
		});

		config.routes.delete("/competition/stop", (ctx) -> {
			CompetitionController.stop(ctx);
		});
	}

}
