package org.xide.ui.menu;

import java.awt.Component;
import java.awt.Container;
import java.awt.GraphicsEnvironment;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import javax.swing.JComboBox;
import javax.swing.JSpinner;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

import io.simpleide.settings.IdeSettings;
import io.simpleide.settings.SettingsService;
import io.simpleide.ui.menubar.ThemeManager;
import io.simpleide.ui.menubar.ThemeManager.ThemeType;

/**
 * Verifies that settings controls show the same values currently applied by SIMPLE-IDE.
 *
 * @since v1.1.0
 * @author BrunoRNS
 */
class SettingsAppearanceTest {

	@Test
	void initializesControlsFromTheActiveAppearanceAndEditorSettings() {
		ThemeManager manager = ThemeManager.getInstance();
		ThemeType previousTheme = manager.getCurrentTheme();
		String previousUiFamily = manager.getUiFontFamily();
		int previousUiSize = manager.getUiFontSize();
		String previousEditorFamily = manager.getEditorFontFamily();
		int previousEditorSize = manager.getEditorFontSize();
		IdeSettings saved = SettingsService.getInstance().getSettings();
		Settings settings = new Settings();

		try {
			List<JComboBox<?>> comboBoxes = new ArrayList<>();
			List<JSpinner> spinners = new ArrayList<>();
			collectControls(settings, comboBoxes, spinners);

			JComboBox<?> theme = comboBoxes.stream()
				.filter(combo -> combo.getItemCount() > 0 && combo.getItemAt(0) instanceof ThemeType)
				.findFirst()
				.orElseThrow();
			List<JComboBox<?>> fonts = comboBoxes.stream().filter(combo -> combo != theme).toList();

			assertThat(manager.getCurrentTheme()).isEqualTo(IdeSettings.parseTheme(saved.getTheme()));
			assertThat(theme.getSelectedItem()).isEqualTo(manager.getCurrentTheme());
			assertThat(fonts).hasSize(2);
			assertAvailableFontSelection(fonts.get(0));
			assertAvailableFontSelection(fonts.get(1));
			assertThat(spinners).extracting(spinner -> spinner.getValue())
				.contains(saved.getUiFontSize(), saved.getEditorFontSize());
			assertThat(manager.getUiFontSize()).isEqualTo(saved.getUiFontSize());
			assertThat(manager.getEditorFontSize()).isEqualTo(saved.getEditorFontSize());
		}
		finally {
			settings.close();
			manager.setFonts(previousUiFamily, previousUiSize, previousEditorFamily, previousEditorSize);
			manager.setTheme(previousTheme);
		}
	}

	private static void assertAvailableFontSelection(JComboBox<?> selector) {
		String selectedFamily = (String) selector.getSelectedItem();
		assertThat(selectedFamily).isNotBlank();
		assertThat(isAvailableFontFamily(selectedFamily)).isTrue();
	}

	private static boolean isAvailableFontFamily(String family) {
		if (family == null) {
			return false;
		}
		if (family.equalsIgnoreCase(IdeSettings.DEFAULT_UI_FONT_FAMILY)
				|| family.equalsIgnoreCase(IdeSettings.DEFAULT_EDITOR_FONT_FAMILY)) {
			return true;
		}
		return Arrays.stream(GraphicsEnvironment.getLocalGraphicsEnvironment().getAvailableFontFamilyNames())
			.anyMatch(available -> available.equalsIgnoreCase(family));
	}

	private static void collectControls(Container container, List<JComboBox<?>> comboBoxes, List<JSpinner> spinners) {
		for (Component child : container.getComponents()) {
			if (child instanceof JComboBox<?> comboBox) {
				comboBoxes.add(comboBox);
			}
			else if (child instanceof JSpinner spinner) {
				spinners.add(spinner);
			}
			if (child instanceof Container nested) {
				collectControls(nested, comboBoxes, spinners);
			}
		}
	}

}
