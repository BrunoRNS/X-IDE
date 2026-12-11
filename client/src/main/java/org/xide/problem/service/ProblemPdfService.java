package org.xide.problem.service;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.net.HttpURLConnection;
import java.net.URI;
import java.net.URL;
import java.net.URLConnection;
import java.security.GeneralSecurityException;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

import javax.net.ssl.HttpsURLConnection;
import javax.net.ssl.SSLContext;
import javax.net.ssl.TrustManager;
import javax.swing.SwingUtilities;

import org.xide.client.sockets.WebSocketClient;
import org.xide.client.tls.ServerCertificateTrustManager;
import org.xide.problem.dto.ProblemDTO;

/**
 * Downloads competition PDFs on demand and caches them, so the WebSocket only carries the
 * lightweight problem list. Downloads run off the Event Dispatch Thread and every
 * callback is delivered on the EDT.
 *
 * @since v1.1.0
 * @author LuisOtavio13
 */
public final class ProblemPdfService {

	private static final Map<Long, byte[]> CACHE = new ConcurrentHashMap<>();

	private static final Map<Long, CompletableFuture<byte[]>> IN_FLIGHT = new ConcurrentHashMap<>();

	private static final ExecutorService EXECUTOR = Executors.newFixedThreadPool(2, task -> {
		Thread thread = new Thread(task, "problem-pdf-loader");
		thread.setDaemon(true);
		return thread;
	});

	private static volatile SSLContext sslContext;

	private ProblemPdfService() {
	}

	/**
	 * Loads a problem PDF, using the cache when available. If another request for the
	 * same problem is already running, both callbacks receive the same result.
	 * @param problem problem whose PDF should be loaded
	 * @param onLoaded called on the EDT with the PDF bytes
	 * @param onError called on the EDT when the download fails
	 */
	public static void load(ProblemDTO problem, Consumer<byte[]> onLoaded, Consumer<Throwable> onError) {
		Objects.requireNonNull(problem, "problem");
		Objects.requireNonNull(problem.id(), "problem id");

		byte[] cached = CACHE.get(problem.id());
		if (cached != null) {
			SwingUtilities.invokeLater(() -> onLoaded.accept(cached));
			return;
		}

		futureFor(problem.id()).whenComplete((data, error) -> SwingUtilities.invokeLater(() -> {
			if (error != null) {
				onError.accept(unwrap(error));
			}
			else {
				onLoaded.accept(data);
			}
		}));
	}

	private static CompletableFuture<byte[]> futureFor(Long id) {
		synchronized (IN_FLIGHT) {
			CompletableFuture<byte[]> existing = IN_FLIGHT.get(id);
			if (existing != null) {
				return existing;
			}

			CompletableFuture<byte[]> created = CompletableFuture.supplyAsync(() -> download(id), EXECUTOR);
			IN_FLIGHT.put(id, created);
			created.whenComplete((data, error) -> {
				synchronized (IN_FLIGHT) {
					IN_FLIGHT.remove(id, created);
				}
				if (data != null) {
					CACHE.put(id, data);
				}
			});
			return created;
		}
	}

	/** Drops cached PDFs, for example when the competition problem list changes. */
	public static void clear() {
		CACHE.clear();
		IN_FLIGHT.clear();
	}

	private static byte[] download(Long id) {
		HttpURLConnection connection = null;

		try {
			URL url = URI.create(baseUrl() + "/competition/problems/" + id + "/pdf").toURL();
			URLConnection opened = url.openConnection();
			connection = (HttpURLConnection) opened;
			connection.setConnectTimeout(5_000);
			connection.setReadTimeout(30_000);
			connection.setRequestProperty("Accept", "application/pdf");

			if (connection instanceof HttpsURLConnection https) {
				https.setSSLSocketFactory(sslContext().getSocketFactory());
				// The certificate is pinned by SHA-256, matching the WebSocket client.
				// Hostname verification would reject the connection when the
				// certificate does not contain the typed IP address.
				https.setHostnameVerifier((host, session) -> true);
			}

			int status = connection.getResponseCode();
			if (status != HttpURLConnection.HTTP_OK) {
				throw new IOException("Could not download problem " + id + ": HTTP " + status);
			}

			try (InputStream input = connection.getInputStream();
					ByteArrayOutputStream output = new ByteArrayOutputStream()) {
				input.transferTo(output);
				return output.toByteArray();
			}
		}
		catch (IOException e) {
			throw new UncheckedIOException(e);
		}
		catch (GeneralSecurityException e) {
			throw new IllegalStateException("Could not download problem " + id + ": TLS error", e);
		}
		catch (Exception e) {
			throw new IllegalStateException("Could not download problem " + id, e);
		}
		finally {
			if (connection != null) {
				connection.disconnect();
			}
		}
	}

	private static String baseUrl() {
		return WebSocketClient.getInstance().getHttpBaseUri().toString();
	}

	private static SSLContext sslContext() throws GeneralSecurityException {
		SSLContext current = sslContext;
		if (current != null) {
			return current;
		}
		synchronized (ProblemPdfService.class) {
			if (sslContext == null) {
				URI baseUri = WebSocketClient.getInstance().getHttpBaseUri();
				SSLContext created = SSLContext.getInstance("TLS");
				created.init(null,
						new TrustManager[] { new ServerCertificateTrustManager(baseUri.getHost(), baseUri.getPort()) },
						null);
				sslContext = created;
			}
			return sslContext;
		}
	}

	private static Throwable unwrap(Throwable error) {
		if (error instanceof CompletionException && error.getCause() != null) {
			return error.getCause();
		}
		return error;
	}

}
