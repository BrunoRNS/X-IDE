package org.xide.http.service;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.ServerSocket;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;

import io.javalin.Javalin;
import io.javalin.http.UploadedFile;
import io.javalin.http.staticfiles.Location;
import io.javalin.util.FileUtil;
import org.eclipse.jetty.http.HttpVersion;
import org.eclipse.jetty.server.HttpConnectionFactory;
import org.eclipse.jetty.server.ServerConnector;
import org.eclipse.jetty.server.SslConnectionFactory;
import org.eclipse.jetty.util.ssl.SslContextFactory;

/**
 * Service for classroom sharing: writes uploaded files (with path sanitization) into a
 * per-classroom upload directory, starts an embedded Javalin static-file server on a free
 * port, and cleans the directory first.
 *
 * @since v1.0.0
 * @author LuisOtavio13
 */
public class ClassService {

	private static final String UPLOADS_DIRECTORY_PROPERTY = "xide.uploads.dir";

	private static final String FIRST_PORT_PROPERTY = "xide.classroom.port";

	private static final String LAST_PORT_PROPERTY = "xide.classroom.port.max";

	private static final String RANGE_ENV = "CLASSROOM_PORT_RANGE";

	private static final int DEFAULT_FIRST_PORT = 8083;

	private static final int DEFAULT_LAST_PORT = 8102;

	private static final String KEYSTORE_PATH = "/etc/nginx/certs/server.p12";

	private static final String KEYSTORE_PASSWORD = "xide";

	public static Javalin createServer(List<UploadedFile> files, List<String> paths, long id) throws IOException {
		Path directory = uploadDirectory(id);
		createFolder(files, paths, directory);
		String staticDirectory = directory.toRealPath().toString();

		int[] range = classroomRange();
		int chosenPort = port(range[0], range[1]);
		boolean tls = tlsEnabled();
		Javalin server = Javalin.create(config -> {
			config.staticFiles.add(staticFiles -> {
				staticFiles.hostedPath = "/";
				// Resolve filesystem aliases before Jetty's static-resource checks,
				// such as /var -> /private/var on macOS or short names on Windows.
				staticFiles.directory = staticDirectory;
				staticFiles.location = Location.EXTERNAL;
			});
			if (tls) {
				config.jetty.addConnector((jetty, http) -> {
					SslContextFactory.Server ssl = new SslContextFactory.Server();
					ssl.setKeyStorePath(KEYSTORE_PATH);
					ssl.setKeyStorePassword(KEYSTORE_PASSWORD);
					ServerConnector connector = new ServerConnector(jetty,
							new SslConnectionFactory(ssl, HttpVersion.HTTP_1_1.asString()),
							new HttpConnectionFactory(http));
					connector.setPort(chosenPort);
					return connector;
				});
			}
		});
		server.start(chosenPort);
		return server;
	}

	/**
	 * Scheme students must use to open a hosted classroom. Inside the container the
	 * embedded servers reuse the Nginx edge keystore, so the whole app stays on HTTPS.
	 * Without a keystore (tests and local runs) the servers fall back to plain HTTP.
	 */
	public static String scheme() {
		return tlsEnabled() ? "https" : "http";
	}

	private static boolean tlsEnabled() {
		return Files.isRegularFile(Path.of(KEYSTORE_PATH));
	}

	public static Path uploadDirectory(long id) {
		String base = System.getProperty(UPLOADS_DIRECTORY_PROPERTY, "uploads");
		return Paths.get(base, String.valueOf(id)).toAbsolutePath().normalize();
	}

	/**
	 * Range of ports a classroom server may use. The compose files publish
	 * {@code CLASSROOM_PORT_RANGE} 1:1 on the host, so a port outside it would be served
	 * inside the container but unreachable from the classroom network.
	 */
	private static int[] classroomRange() {
		Integer first = Integer.getInteger(FIRST_PORT_PROPERTY);
		Integer last = Integer.getInteger(LAST_PORT_PROPERTY);
		if (first != null) {
			return new int[] { first, last != null ? last : 65535 };
		}

		int[] environment = parseRange(System.getenv(RANGE_ENV));
		if (environment != null) {
			return new int[] { environment[0], last != null ? last : environment[1] };
		}

		return new int[] { DEFAULT_FIRST_PORT, last != null ? last : DEFAULT_LAST_PORT };
	}

	private static int[] parseRange(String configured) {
		if (configured == null || configured.isBlank()) {
			return null;
		}

		String[] parts = configured.trim().split("-", 2);
		try {
			int first = Integer.parseInt(parts[0].trim());
			int last = parts.length > 1 ? Integer.parseInt(parts[1].trim()) : first;
			return first >= 1 && first <= last && last <= 65535 ? new int[] { first, last } : null;
		}
		catch (NumberFormatException e) {
			return null;
		}
	}

	private static int port(int initial, int last) {
		for (int p = initial; p <= last; p++) {
			try (ServerSocket socket = new ServerSocket(p)) {
				return socket.getLocalPort();
			}
			catch (Exception ignored) {
			}
		}
		throw new RuntimeException("No free classroom port between " + initial + " and " + last);
	}

	private static void createFolder(List<UploadedFile> files, List<String> paths, Path directory) throws IOException {
		delete(directory);
		Files.createDirectories(directory);

		for (int i = 0; i < files.size(); i++) {
			UploadedFile file = files.get(i);
			String filename = i < paths.size() && !paths.get(i).isBlank() ? paths.get(i) : file.filename();
			if (filename == null || filename.isBlank()) {
				continue;
			}

			Path target = directory.resolve(filename.replace('\\', '/')).normalize();
			if (!target.startsWith(directory)) {
				throw new IOException("Invalid file path: " + filename);
			}

			Path parent = target.getParent();
			if (parent != null) {
				Files.createDirectories(parent);
			}

			FileUtil.streamToFile(file.content(), target.toString());
		}
	}

	private static void delete(Path directory) throws IOException {
		if (!Files.exists(directory)) {
			return;
		}

		try (Stream<Path> paths = Files.walk(directory)) {
			paths.sorted(Comparator.reverseOrder()).forEach((path) -> {
				try {
					Files.delete(path);
				}
				catch (IOException e) {
					throw new UncheckedIOException(e);
				}
			});
		}
		catch (UncheckedIOException e) {
			throw e.getCause();
		}
	}

}
