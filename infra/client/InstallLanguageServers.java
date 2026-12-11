import java.nio.file.Path;
import java.util.List;

import io.simpleide.api.LanguageServers;
import io.simpleide.lsp.dowload.LspManager;
import io.simpleide.lsp.dowload.LspServer;

/**
 * Pre-installs the language servers supported by the bundled SIMPLE-IDE registry.
 */
public final class InstallLanguageServers {

	private InstallLanguageServers() {
	}

	public static void main(String[] args) {
		List<String> languageIds = LspManager.getRegistry()
			.getServers()
			.stream()
			.filter(LspServer::isSupportedOnCurrentPlatform)
			.map(LspServer::getLanguageId)
			.filter(LanguageServers::isSupported)
			.distinct()
			.sorted()
			.toList();
		if (languageIds.isEmpty()) {
			throw new IllegalStateException("No supported language servers were found");
		}

		Path workspace = Path.of("/opt/xide/lsp-workspace");
		for (String languageId : languageIds) {
			List<String> command = LspManager.getComandRun(languageId, workspace);
			if (command.isEmpty()) {
				throw new IllegalStateException("No language server was installed for " + languageId);
			}
			System.out.println(languageId + ": " + command);
		}
	}

}
