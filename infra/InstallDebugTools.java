import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import io.simpleide.dap.DapAdapter;
import io.simpleide.dap.DapInstaller;
import io.simpleide.dap.DapRegistry;
import io.simpleide.language.config.LangPlatform;
import io.simpleide.lsp.dowload.LspManager;

/**
 * Build-time helper that pre-installs the tooling the debug controller needs.
 *
 * <p>
 * The worker firewall blocks open-vsx.org, GitHub and the Eclipse download site at
 * runtime, so every debug adapter must be present in {@code $HOME/.simpleide/dap} and
 * the Java language server in {@code $HOME/.simpleide/lsp} before the container starts.
 * Java debugging goes through the JDT language server, while JavaScript, Python and Go
 * use the standalone DAP adapters.
 *
 * <p>
 * The {@code java-debug} plugin is an OSGi bundle, not a standalone adapter. The JDT
 * language server only starts bundles listed in {@code config.ini}, so the plugin jar is
 * copied into {@code plugins/} and appended to {@code osgi.bundles}. Without this, the
 * {@code vscode.java.startDebugSession} command has no delegate and Java debug sessions
 * fail after the language server starts.
 *
 * @since v1.1.0
 * @author BrunoRNS
 */
public final class InstallDebugTools {

	private static final Pattern OSGI_BUNDLES = Pattern.compile("(?m)^osgi\\.bundles=(.*)$");

	private InstallDebugTools() {
	}

	/**
	 * Installs every debug adapter and registers the java-debug bundle with the JDT
	 * language server.
	 * @param args unused
	 * @throws Exception when an adapter or language server cannot be installed
	 */
	public static void main(String[] args) throws Exception {
		LangPlatform platform = LangPlatform.getCurrentPlatform();
		DapRegistry registry = DapRegistry.loadDefault();
		Path javaDebugDirectory = null;
		for (String language : registry.getLanguages()) {
			DapAdapter adapter = registry.findForPlatform(platform, language);
			if (adapter == null) {
				continue;
			}
			if (!DapInstaller.isInstalled(adapter)) {
				DapInstaller.install(adapter, adapter.downloadFor(platform));
			}
			Path installDirectory = DapInstaller.getInstallDirectory(adapter);
			if ("java".equals(language)) {
				javaDebugDirectory = installDirectory;
			}
			System.out.println(language + ": " + adapter.getId() + " at " + installDirectory);
		}

		Path workspace = Path.of("/opt/xide").toAbsolutePath();
		List<String> command = LspManager.getComandRun("java", workspace);
		System.out.println("java: " + command);
		registerJavaDebugPlugin(command, javaDebugDirectory);
	}

	/**
	 * Adds the {@code java-debug} bundle to the JDT language server installation.
	 * @param command resolved language server command
	 * @param javaDebugDirectory installed java-debug adapter directory
	 * @throws IOException when the language server files cannot be updated
	 */
	private static void registerJavaDebugPlugin(List<String> command, Path javaDebugDirectory) throws IOException {
		if (javaDebugDirectory == null) {
			throw new IOException("The java-debug adapter was not installed");
		}
		int index = command.indexOf("-configuration");
		if (index < 0 || index + 1 >= command.size()) {
			throw new IOException("The JDT language server command has no -configuration argument");
		}
		Path configDirectory = Path.of(command.get(index + 1)).toAbsolutePath().normalize();
		Path serverDirectory = configDirectory.getParent();
		if (serverDirectory == null) {
			throw new IOException("Unable to locate the JDT language server directory");
		}
		Path plugin = findPlugin(javaDebugDirectory);
		Path plugins = Files.createDirectories(serverDirectory.resolve("plugins"));
		Path installed = plugins.resolve(plugin.getFileName());
		Files.copy(plugin, installed, StandardCopyOption.REPLACE_EXISTING);
		Path dropins = Files.createDirectories(serverDirectory.resolve("dropins"));
		Files.copy(plugin, dropins.resolve(plugin.getFileName()), StandardCopyOption.REPLACE_EXISTING);

		Path config = configDirectory.resolve("config.ini");
		String content = Files.readString(config);
		String bundle = installed.getFileName().toString();
		if (!content.contains(bundle)) {
			Matcher matcher = OSGI_BUNDLES.matcher(content);
			if (!matcher.find()) {
				throw new IOException("config.ini has no osgi.bundles entry");
			}
			content = content.substring(0, matcher.end()) + ",reference\\:file\\:" + bundle + "@4"
					+ content.substring(matcher.end());
			Files.writeString(config, content);
		}
		System.out.println("java-debug: " + bundle + " registered in " + config);
	}

	/**
	 * Finds the java-debug OSGi bundle in an installed adapter.
	 * @param javaDebugDirectory installed adapter directory
	 * @return the plugin JAR
	 * @throws IOException when the plugin is missing
	 */
	private static Path findPlugin(Path javaDebugDirectory) throws IOException {
		Path server = javaDebugDirectory.resolve("extension").resolve("server");
		if (!Files.isDirectory(server)) {
			throw new IOException("The java-debug adapter has no extension/server directory");
		}
		try (Stream<Path> files = Files.list(server)) {
			return files.filter(path -> isJavaDebugPlugin(path)).findFirst()
				.orElseThrow(() -> new IOException("The java-debug plugin jar was not found in " + server));
		}
	}

	/**
	 * Reports whether a file is the java-debug OSGi bundle.
	 * @param path candidate file
	 * @return {@code true} for the plugin JAR
	 */
	private static boolean isJavaDebugPlugin(Path path) {
		String name = path.getFileName().toString();
		return name.startsWith("com.microsoft.java.debug.plugin-") && name.endsWith(".jar");
	}

}
