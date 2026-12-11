package org.xide.editor.ui;

import java.awt.Component;
import java.awt.Container;

import javax.swing.JButton;
import javax.swing.JTextArea;
import javax.swing.KeyStroke;
import javax.swing.SwingUtilities;
import javax.swing.text.DefaultEditorKit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

import org.junit.jupiter.api.Test;

import io.simpleide.ui.io.IOPanel;

/**
 * Verifies the execution actions and SIMPLE-IDE I/O panel are part of the editor tab.
 */
class EditorExecutionPanelTest {

	@Test
	void keepsTestDebugSubmitAndIoPanelInTheEditorTab() throws Exception {
		SwingUtilities.invokeAndWait(() -> {
			try (XEditor editor = new XEditor()) {
				assertNotNull(findButton(editor, "Test"));
				assertNotNull(findButton(editor, "Debug"));
				assertNotNull(findButton(editor, "Submit"));
				IOPanel ioPanel = findComponent(editor, IOPanel.class);
				assertNotNull(ioPanel);
				for (String action : new String[] { "Continue", "Pause", "Step Over", "Step Into", "Step Out",
						"Stop" }) {
					assertNotNull(findButton(ioPanel.getDebugControls(), action));
				}
			}
		});
	}

	@Test
	void keepsEnterAsLineBreakInTheProgramInput() throws Exception {
		SwingUtilities.invokeAndWait(() -> {
			try (XEditor editor = new XEditor()) {
				IOPanel ioPanel = findComponent(editor, IOPanel.class);
				assertNotNull(ioPanel);
				JTextArea input = ioPanel.getInputArea();
				Object enterAction = input.getInputMap().get(KeyStroke.getKeyStroke("ENTER"));
				assertEquals(DefaultEditorKit.insertBreakAction, enterAction);
				assertNotNull(input.getActionMap().get(enterAction));
			}
		});
	}

	private static JButton findButton(Container container, String text) {
		Component found = findComponent(container, JButton.class,
				component -> text.equals(((JButton) component).getText()));
		return found instanceof JButton button ? button : null;
	}

	private static <T extends Component> T findComponent(Container container, Class<T> type) {
		Component found = findComponent(container, type, type::isInstance);
		return found == null ? null : type.cast(found);
	}

	private static Component findComponent(Container container, Class<?> type,
			java.util.function.Predicate<Component> match) {
		for (Component child : container.getComponents()) {
			if (type.isInstance(child) && match.test(child)) {
				return child;
			}
			if (child instanceof Container nested) {
				Component found = findComponent(nested, type, match);
				if (found != null) {
					return found;
				}
			}
		}
		return null;
	}

}
