package org.xide.websocket.client;

import java.io.IOException;
import java.net.InetAddress;
import java.net.URI;
import java.net.URLEncoder;
import java.net.UnknownHostException;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.logging.Level;
import java.util.logging.Logger;

import javax.net.ssl.SSLContext;
import javax.net.ssl.TrustManager;

import jakarta.websocket.DeploymentException;
import jakarta.websocket.Session;
import org.glassfish.tyrus.client.ClientManager;
import org.glassfish.tyrus.client.ClientProperties;
import org.glassfish.tyrus.client.SslEngineConfigurator;
import org.xide.config.SubmitConfig;
import org.xide.protocol.SocketMessage;
import org.xide.protocol.SocketMessageCodec;
import org.xide.sockets.annotations.WebSocketRouter;
import org.xide.sockets.annotations.WebSocketScanner;

/**
 * Outbound WebSocket client that keeps the submit worker connected to the main server.
 *
 * <p>
 * The worker never listens for connections: it connects to the main server, receives
 * requests on that link, and sends responses and debug events back over the same session.
 * A disconnect is retried forever with the configured delay, which lets the worker start
 * before the server certificate exists and survive server restarts.
 *
 * @since v1.1.0
 * @author BrunoRNS
 */
public final class WorkerClient {

	private static final Logger LOGGER = Logger.getLogger(WorkerClient.class.getName());

	/**
	 * Package scanned for worker controllers.
	 */
	public static final String CONTROLLER_PACKAGE = "org.xide.websocket";

	private final SubmitConfig config;

	private final WebSocketRouter router = new WebSocketRouter();

	private final Object sendLock = new Object();

	private volatile ClientManager manager;

	private volatile Session session;

	private volatile CountDownLatch closed = new CountDownLatch(1);

	/**
	 * Creates the client and registers every worker controller found on the classpath.
	 * @param config worker configuration
	 */
	public WorkerClient(SubmitConfig config) {
		this(config, WebSocketScanner.scan(WorkerClient.CONTROLLER_PACKAGE));
	}

	/**
	 * Creates the client with an explicit controller list.
	 * @param config worker configuration
	 * @param controllers controllers selected for this worker role
	 */
	public WorkerClient(SubmitConfig config, List<Object> controllers) {
		this.config = config;
		for (Object controller : controllers) {
			router.register(controller);
		}
	}

	/**
	 * Connects and reconnects until the thread is interrupted.
	 */
	public void runForever() {
		while (!Thread.currentThread().isInterrupted()) {
			try {
				connect();
				closed.await();
			}
			catch (InterruptedException error) {
				Thread.currentThread().interrupt();
				break;
			}
			catch (IOException | DeploymentException | GeneralSecurityException | RuntimeException error) {
				LOGGER.log(Level.WARNING, "Unable to connect to the main server: " + error.getMessage(), error);
			}
			closeQuietly();
			try {
				CountDownLatch delay = new CountDownLatch(1);
				delay.await(config.reconnectDelayMs(), TimeUnit.MILLISECONDS);
			}
			catch (InterruptedException error) {
				Thread.currentThread().interrupt();
				break;
			}
		}
	}

	/**
	 * Opens one connection to the main server.
	 * @throws IOException when the server cannot be resolved or reached
	 * @throws DeploymentException when the WebSocket endpoint cannot be deployed
	 * @throws GeneralSecurityException when the TLS context cannot be created
	 */
	private void connect() throws IOException, DeploymentException, GeneralSecurityException {
		ClientManager clientManager = ClientManager.createClient();
		URI uri = URI.create(withToken(config.serverUrl()));
		verifyPinnedServer(uri);
		if (isSecure(uri)) {
			configureSsl(clientManager);
		}
		disableRedirects(clientManager);
		closed = new CountDownLatch(1);
		manager = clientManager;
		session = clientManager.connectToServer(new WorkerEndpoint(router, this), uri);
	}

	/**
	 * Reports whether the endpoint uses TLS.
	 * @param uri endpoint URI
	 * @return {@code true} for {@code wss}
	 */
	private static boolean isSecure(URI uri) {
		return "wss".equalsIgnoreCase(uri.getScheme());
	}

	/**
	 * Installs the fingerprint trust manager. Hostname verification stays disabled
	 * because the certificate is authenticated by fingerprint, not by its SAN.
	 * @param clientManager Tyrus client
	 * @throws GeneralSecurityException when the TLS context cannot be created
	 */
	private void configureSsl(ClientManager clientManager) throws GeneralSecurityException {
		SSLContext sslContext = SSLContext.getInstance("TLS");
		TrustManager trustManager = new PinnedTrustManager(config.tlsFingerprint(), config.tlsCertificate());
		sslContext.init(null, new TrustManager[] { trustManager }, null);
		SslEngineConfigurator sslConfigurator = new SslEngineConfigurator(sslContext);
		sslConfigurator.setHostVerificationEnabled(false);
		clientManager.getProperties().put(ClientProperties.SSL_ENGINE_CONFIGURATOR, sslConfigurator);
	}

	/**
	 * Disables HTTP redirects so the worker cannot be moved to another host.
	 * @param clientManager Tyrus client
	 */
	private static void disableRedirects(ClientManager clientManager) {
		clientManager.getProperties().put(ClientProperties.REDIRECT_ENABLED, false);
	}

	/**
	 * Builds the connect URL, appending the optional shared worker token.
	 * @param url configured server URL
	 * @return the URL including the token
	 * @throws IOException when the token cannot be encoded
	 */
	private String withToken(String url) throws IOException {
		String token = config.workerToken();
		if (token == null || token.isBlank()) {
			return url;
		}
		String separator = url.contains("?") ? "&" : "?";
		String encoded = URLEncoder.encode(token, StandardCharsets.UTF_8);
		return url + separator + "token=" + encoded;
	}

	/**
	 * Refuses to connect when the main server does not resolve to the single address
	 * captured at startup. Both the pin and the URL host may be names or literal IPs;
	 * resolution failures are fatal instead of silently disabling the check.
	 * @param uri endpoint URI
	 * @throws IOException when the resolved address does not match the pin
	 */
	private void verifyPinnedServer(URI uri) throws IOException {
		String pinned = config.serverIp();
		String host = uri.getHost();
		if (pinned == null || pinned.isBlank() || host == null) {
			return;
		}
		Set<String> allowed = resolveAddresses(pinned);
		Set<String> target = resolveAddresses(host);
		if (!containsAny(allowed, target)) {
			throw new IOException(
					"The main server " + host + " resolves to " + target + " but this worker is pinned to " + pinned
							+ " (" + allowed + "); restart the worker JAR to change it");
		}
	}

	/**
	 * Reports whether two address sets overlap.
	 * @param allowed pinned addresses
	 * @param target resolved endpoint addresses
	 * @return {@code true} when at least one address matches
	 */
	private static boolean containsAny(Set<String> allowed, Set<String> target) {
		for (String address : allowed) {
			if (target.contains(address)) {
				return true;
			}
		}
		return false;
	}

	/**
	 * Resolves a host to its address set.
	 * @param host host name or literal address
	 * @return the resolved addresses
	 * @throws IOException when the host cannot be resolved
	 */
	private static Set<String> resolveAddresses(String host) throws IOException {
		if (host.matches("[0-9a-fA-F:.]+")) {
			return Set.of(host);
		}
		try {
			InetAddress[] resolved = InetAddress.getAllByName(host);
			Set<String> addresses = new HashSet<>();
			for (InetAddress address : resolved) {
				addresses.add(address.getHostAddress());
			}
			return Set.copyOf(addresses);
		}
		catch (UnknownHostException error) {
			throw new IOException("Unable to resolve pinned server address " + host, error);
		}
	}

	/**
	 * Records the session opened by the endpoint.
	 * @param opened opened session
	 */
	public void opened(Session opened) {
		this.session = opened;
	}

	/**
	 * Releases the reconnect loop after the endpoint closes.
	 */
	public void closed() {
		closed.countDown();
	}

	/**
	 * Sends a frame to the main server.
	 * @param message frame to send
	 */
	public void send(SocketMessage message) {
		Session active = session;
		if (active == null || !active.isOpen()) {
			LOGGER.fine(() -> "Dropping " + message.route() + ": the main server is not connected");
			return;
		}
		synchronized (sendLock) {
			try {
				active.getBasicRemote().sendText(SocketMessageCodec.encode(message));
			}
			catch (Exception error) {
				LOGGER.log(Level.WARNING, "Failed to send a worker frame", error);
			}
		}
	}

	/**
	 * Reports whether the main server link is open.
	 * @return {@code true} when connected
	 */
	public boolean isConnected() {
		Session active = session;
		return active != null && active.isOpen();
	}

	/**
	 * Closes the current session and client without failing the reconnect loop.
	 */
	private void closeQuietly() {
		Session active = session;
		if (active != null && active.isOpen()) {
			try {
				active.close();
			}
			catch (IOException ignored) {
			}
		}
		ClientManager activeManager = manager;
		if (activeManager != null) {
			activeManager.shutdown();
		}
		session = null;
		manager = null;
	}

}
