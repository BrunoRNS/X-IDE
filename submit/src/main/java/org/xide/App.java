package org.xide;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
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
		if (isToolchainCheck(args)) {
			checkToolchains();
			return;
		}
		SubmitConfig config = SubmitConfig.fromEnvironment();
		prepareWorkspace(config);
		Languages.installAvailable();
		if (config.validateToolchains()) {
			ValidateToolchains.requireAll();
		}
		WorkerService service = WorkerService.create(config);
		List<Object> controllers = selectedControllers(config);
		registerFeatures(service, controllers);
		WorkerClient client = new WorkerClient(config, controllers);
		service.setEventSink((route, payload) -> client.send(SocketMessage.text(route, payload)));
		service.setConnectionProbe(() -> client.isConnected());
		installShutdownHook(service);
		LOGGER.info(() -> "Worker roles " + config.roles() + " connecting to " + config.serverUrl());
		client.runForever();
	}

	/**
	 * Reports whether the command only checks the installed toolchains.
	 * @param args command line arguments
	 * @return {@code true} for {@code --check-toolchains}
	 */
	private static boolean isToolchainCheck(String[] args) {
		return args.length > 0 && "--check-toolchains".equals(args[0]);
	}

	/**
	 * Creates the worker workspace before any execution starts.
	 * @param config worker configuration
	 * @throws IOException when the workspace cannot be created
	 */
	private static void prepareWorkspace(SubmitConfig config) throws IOException {
		Path root = config.workspaceRoot();
		Files.createDirectories(root);
		Path temporary = root.resolve("tmp");
		Files.createDirectories(temporary);
	}

	/**
	 * Scans the worker controllers and keeps only the roles enabled in this process.
	 * @param config worker configuration
	 * @return the controllers to register
	 */
	private static List<Object> selectedControllers(SubmitConfig config) {
		List<Object> scanned = WebSocketScanner.scan(CONTROLLER_PACKAGE);
		List<Object> controllers = new ArrayList<>();
		for (Object controller : scanned) {
			if (controller instanceof WorkerFeature feature) {
				if (config.roleEnabled(feature.role())) {
					controllers.add(controller);
				}
			}
			else {
				controllers.add(controller);
			}
		}
		return controllers;
	}

	/**
	 * Registers every controller that contributes a worker feature.
	 * @param service worker runtime
	 * @param controllers selected controllers
	 */
	private static void registerFeatures(WorkerService service, List<Object> controllers) {
		for (Object controller : controllers) {
			if (controller instanceof WorkerFeature feature) {
				service.registerFeature(feature);
			}
		}
	}

	/**
	 * Installs the shutdown hook that closes the worker runtime.
	 * @param service worker runtime
	 */
	private static void installShutdownHook(WorkerService service) {
		Thread hook = new Thread(() -> service.close(), "xide-worker-shutdown");
		Runtime.getRuntime().addShutdownHook(hook);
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
