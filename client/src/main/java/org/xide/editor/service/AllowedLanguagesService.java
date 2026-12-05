package org.xide.editor.service;

import java.beans.PropertyChangeListener;
import java.beans.PropertyChangeSupport;
import java.util.List;

import org.xide.editor.dto.AllowedLanguageDTO;

/**
 * Holds the language allowlist received with the active competition's problem list.
 *
 * @since v1.1.0
 * @author BrunoRNS
 */
public final class AllowedLanguagesService {

	private static final PropertyChangeSupport SUPPORT = new PropertyChangeSupport(AllowedLanguagesService.class);

	private static volatile List<AllowedLanguageDTO> allowedLanguages = List.of();

	private AllowedLanguagesService() {
	}

	public static List<AllowedLanguageDTO> getAllowedLanguages() {
		return allowedLanguages;
	}

	public static synchronized void setAllowedLanguages(List<AllowedLanguageDTO> languages) {
		List<AllowedLanguageDTO> previous = allowedLanguages;
		allowedLanguages = languages == null ? List.of() : List.copyOf(languages);
		SUPPORT.firePropertyChange("allowedLanguages", previous, allowedLanguages);
	}

	public static void addListener(PropertyChangeListener listener) {
		SUPPORT.addPropertyChangeListener(listener);
	}

	public static void removeListener(PropertyChangeListener listener) {
		SUPPORT.removePropertyChangeListener(listener);
	}

}
