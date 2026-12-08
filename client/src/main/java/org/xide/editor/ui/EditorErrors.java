package org.xide.editor.ui;

/**
 * Formats exceptions for display in the editor console.
 *
 * @since v1.1.0
 * @author BrunoRNS
 */
public final class EditorErrors {

	private EditorErrors() {
	}

	/**
	 * Returns the most specific non-blank message available for an error.
	 * @param error reported failure
	 * @return the cause message, or the exception type when no message exists
	 */
	public static String message(Throwable error) {
		Throwable cause = error.getCause();
		Throwable reported = cause == null ? error : cause;
		String message = reported.getMessage();
		return message == null || message.isBlank() ? reported.getClass().getSimpleName() : message;
	}

}
