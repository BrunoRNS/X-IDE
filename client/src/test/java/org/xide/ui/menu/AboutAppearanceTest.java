package org.xide.ui.menu;

import java.awt.Component;
import java.awt.Container;
import java.util.ArrayList;
import java.util.List;

import javax.swing.UIManager;

import static org.awaitility.Awaitility.await;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

import org.junit.jupiter.api.Test;

import io.simpleide.ui.menubar.ThemeManager;
import io.simpleide.ui.menubar.ThemeManager.ThemeType;

/**
 * Verifies that About's embedded examples follow SIMPLE-IDE theme and font settings.
 *
 * @since v1.1.0
 * @author BrunoRNS
 */
class AboutAppearanceTest {

	@Test
	void codeExamplesFollowThemeAndFontChanges() {
		ThemeManager themes = ThemeManager.getInstance();
		ThemeType previousTheme = themes.getCurrentTheme();
		String previousUiFamily = themes.getUiFontFamily();
		int previousUiSize = themes.getUiFontSize();
		String previousEditorFamily = themes.getEditorFontFamily();
		int previousEditorSize = themes.getEditorFontSize();
		About about = new About();
		List<io.simpleide.ui.editor.Editor> editors = editorComponents(about);

		try {
			assertEquals(10, editors.size());
			List<java.awt.Color> previousForegrounds = editors.stream().map(Component::getForeground).toList();
			ThemeType nextTheme = previousTheme == ThemeType.DARK ? ThemeType.LIGHT : ThemeType.DARK;
			themes.setTheme(nextTheme);

			await().untilAsserted(() -> {
				assertEquals(nextTheme, themes.getCurrentTheme());
				for (int index = 0; index < editors.size(); index++) {
					assertNotEquals(previousForegrounds.get(index), editors.get(index).getForeground());
				}
			});

			themes.setFonts("Serif", 21, "Monospaced", 23);
			themes.refreshFonts();
			await().untilAsserted(() -> {
				assertEquals(21, UIManager.getFont("Label.font").getSize());
				for (io.simpleide.ui.editor.Editor editor : editors) {
					assertEquals(23, editor.getFont().getSize());
				}
			});
		}
		finally {
			themes.setTheme(previousTheme);
			themes.setFonts(previousUiFamily, previousUiSize, previousEditorFamily, previousEditorSize);
			themes.refreshFonts();
			about.close();
		}
	}

	private static List<io.simpleide.ui.editor.Editor> editorComponents(Container container) {
		List<io.simpleide.ui.editor.Editor> editors = new ArrayList<>();
		for (Component child : container.getComponents()) {
			if (child instanceof io.simpleide.ui.editor.Editor editor) {
				editors.add(editor);
			}
			else if (child instanceof Container nested) {
				editors.addAll(editorComponents(nested));
			}
		}
		return editors;
	}

}
