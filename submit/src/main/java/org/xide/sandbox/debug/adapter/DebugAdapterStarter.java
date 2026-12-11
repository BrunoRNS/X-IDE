package org.xide.sandbox.debug.adapter;

import java.io.IOException;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import org.xide.language.Language;

import io.simpleide.api.Debugger;
import io.simpleide.api.LanguageServers;
import io.simpleide.dap.DapAdapter;
import io.simpleide.dap.DapManager;
import io.simpleide.dap.DapRegistry;
import io.simpleide.dap.DapSession;
import io.simpleide.dap.JavaDebugBridge;
import io.simpleide.language.config.LangPlatform;
import io.simpleide.lsp.client.LspClient;

/**
 * Starts the SIMPLE-IDE debug adapter selected for one supported language.
 *
 * @since v1.1.0
 * @author BrunoRNS
 */
public final class DebugAdapterStarter {

	private DebugAdapterStarter() {
	}

	/**
	 * Starts the language adapter and returns its active session.
	 * @param language requested language
	 * @param source source file
	 * @param breakpoints requested breakpoints
	 * @param stdinFile input file for adapters that launch the debuggee internally
	 * @param listener adapter listener
	 * @return the started session
	 * @throws DapManager.DapUnavailableException when the adapter cannot start
	 */
	public static DapSession start(Language language, Path source, List<Integer> breakpoints, Path stdinFile,
			DapSession.Listener listener) throws DapManager.DapUnavailableException {
		if (language == Language.JAVASCRIPT || language == Language.GO) {
			DapRegistry registry = DapRegistry.loadDefault();
			List<DapAdapter> adapters = registry.getAdapters().stream().map(adapter -> {
				if (language == Language.JAVASCRIPT && !"js-debug".equals(adapter.getId())
						|| language == Language.GO && !"delve".equals(adapter.getId())) {
					return adapter;
				}
				Map<String, Object> launchArguments = new HashMap<>(adapter.getLaunchArguments());
				if (language == Language.JAVASCRIPT) {
					launchArguments.put("console", "integratedTerminal");
				}
				else {
					launchArguments.put("stdinFrom", Objects.requireNonNull(stdinFile).toString());
				}
				return new DapAdapter(adapter.getId(), adapter.getName(), adapter.getVersion(), adapter.getLanguageId(),
						adapter.getCommand(), adapter.getArguments(), adapter.getDownloads(), adapter.getTransport(),
						launchArguments, adapter.getEnvironment());
			}).toList();
			return new DapManager(new DapRegistry(adapters), LangPlatform.getCurrentPlatform()).start(source,
					breakpoints, listener);
		}
		if (language != Language.JAVA) {
			return Debugger.start(source, breakpoints, listener);
		}
		try {
			LspClient client = LanguageServers.connect(source, null).get(60, TimeUnit.SECONDS);
			JavaDebugBridge.JavaDebugClient debugClient = client::executeCommand;
			int port = JavaDebugBridge.startDebugSession(debugClient);
			Map<String, Object> launchArguments = JavaDebugBridge.launchArguments(debugClient, source);
			launchArguments.put("console", "integratedTerminal");
			DapSession session = new DapSession(source, port, launchArguments, listener);
			session.start(breakpoints);
			return session;
		}
		catch (InterruptedException error) {
			Thread.currentThread().interrupt();
			throw new DapManager.DapUnavailableException("Java language server startup was interrupted", error);
		}
		catch (IOException error) {
			throw new DapManager.DapUnavailableException("Java debug session startup failed: " + error.getMessage(),
					error);
		}
		catch (ExecutionException | TimeoutException | RuntimeException error) {
			throw new DapManager.DapUnavailableException(
					"Java debugging requires the JDT language server: " + error.getMessage(), error);
		}
	}

}
