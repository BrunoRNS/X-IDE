package org.xide;

import java.io.IOException;
import java.nio.file.Files;
import java.util.logging.Level;
import java.util.logging.Logger;

import org.xide.config.SubmitConfig;
import org.xide.language.ValidateToolchains;
import org.xide.protocol.SocketMessage;
import org.xide.websocket.client.WorkerClient;

import io.simpleide.api.Languages;

/**
 * Entry point of the isolated submit worker.
 *
 * <p>
 * The worker prepares the SIMPLE-IDE 1.1.0 language registry, validates the required
 * toolchains, installs the execution service and then connects outbound to the main
 * server. It never opens a listening socket; the main server is the only peer.
 *
 * @since v1.1.0
 * @author BrunoRNS
 */
public final class App {

	private static final Logger LOGGER = Logger.getLogger(App.class.getName());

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

		WorkerClient client = new WorkerClient(config);
		SubmitService service = SubmitService.create(config,
				event -> client.send(SocketMessage.text("/debug/event", event)));
		service.setConnectionProbe(client::isConnected);
		Runtime.getRuntime().addShutdownHook(new Thread(service::close, "xide-submit-shutdown"));

		LOGGER.info(() -> "Submit worker connecting to " + config.serverUrl());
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
