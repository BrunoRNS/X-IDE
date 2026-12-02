package org.xide;

import java.io.IOException;
import java.nio.file.Files;
import java.util.List;
import java.util.logging.Level;
import java.util.logging.Logger;

import org.xide.config.SubmitConfig;
import org.xide.language.ValidateToolchains;
import org.xide.protocol.SocketMessage;
import org.xide.sockets.annotations.WebSocketScanner;
import org.xide.websocket.client.WorkerClient;

import io.simpleide.api.Languages;

/**
 * Entry point of the isolated worker.
 *
 * <p>
 * The worker prepares the SIMPLE-IDE 1.1.0 language registry, validates the required
 * toolchains, installs the shared execution runtime and then connects outbound to the
 * main server. It never opens a listening socket; the main server is the only peer.
 *
 * <p>
 * The controllers found in {@code org.xide.websocket} depend on the branch: the core
 * branch always provides the health routes, and the feature branches add the execution
 * routes. {@code SUBMIT_ROLES} filters those controllers at startup, so one image can run
 * a single role or every role together.
 *
 * @since v1.1.0
 * @author BrunoRNS
 */
public final class App {

	private static final Logger LOGGER = Logger.getLogger(App.class.getName());

	private static final String CONTROLLER_PACKAGE = "org.xide.websocket";

	private App() {
	}

	/**
	 * Starts the worker.
	 * @param args unused
	 * @throws IOException when the workspace cannot be created
	 */
	public static void main(String[] args) throws IOException {
		if (args.length > 0 && "--check-toolchains".equals(args[0])) {
			checkToolchains();
			return;
		}
		SubmitConfig config = SubmitConfig.fromEnvironment();
		Files.createDirectories(config.workspaceRoot());
		Files.createDirectories(config.workspaceRoot().resolve("tmp"));

		Languages.installAvailable();
		if (config.validateToolchains()) {
			ValidateToolchains.requireAll();
		}

		WorkerService service = WorkerService.create(config);
		// The scanner returns an immutable list; keep only the roles enabled for this
		// worker before the client is built.
		List<Object> controllers = new java.util.ArrayList<>(WebSocketScanner.scan(CONTROLLER_PACKAGE));
		controllers
			.removeIf(controller -> controller instanceof WorkerFeature feature && !config.roleEnabled(feature.role()));
		controllers.stream()
			.filter(WorkerFeature.class::isInstance)
			.map(WorkerFeature.class::cast)
			.forEach(service::registerFeature);

		WorkerClient client = new WorkerClient(config, controllers);
		service.setEventSink((route, payload) -> client.send(SocketMessage.text(route, payload)));
		service.setConnectionProbe(client::isConnected);
		Runtime.getRuntime().addShutdownHook(new Thread(service::close, "xide-worker-shutdown"));

		LOGGER.info(() -> "Worker roles " + config.roles() + " connecting to " + config.serverUrl());
		client.runForever();
	}

	/**
	 * Reports the installed toolchains and exits; used by the container health check.
	 */
	public static void checkToolchains() {
		Languages.installAvailable();
		try {
			ValidateToolchains.requireAll();
			System.out.println("toolchains: ok");
		}
		catch (IllegalStateException error) {
			LOGGER.log(Level.SEVERE, error.getMessage());
			System.exit(1);
		}
	}

}
