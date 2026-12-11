package org.xide.editor.ui;

import java.awt.Component;
import java.awt.Container;
import java.util.Map;
import java.util.function.Consumer;

import javax.swing.JButton;

/**
 * Binds the SIMPLE-IDE debug toolbar buttons to debug actions and toggles them together.
 *
 * @since v1.1.0
 * @author BrunoRNS
 */
public final class DebugControls {

	private static final Map<String, String> ACTIONS = Map.of("Continue", "resume", "Pause", "pause", "Step Over",
			"stepOver", "Step Into", "stepInto", "Step Out", "stepOut", "Stop", "stop");

	private final transient Container controls;

	public DebugControls(Container controls, Consumer<String> actionSink) {
		this.controls = controls;
		bind(controls, actionSink);
		setEnabled(false);
	}

	/**
	 * Enables or disables every debug control.
	 * @param enabled the new enabled state
	 */
	public void setEnabled(boolean enabled) {
		for (Component component : controls.getComponents()) {
			setEnabledRecursively(component, enabled);
		}
	}

	private static void bind(Container container, Consumer<String> actionSink) {
		for (Component component : container.getComponents()) {
			if (component instanceof JButton button) {
				String action = ACTIONS.get(button.getText());
				if (action != null) {
					button.addActionListener(event -> actionSink.accept(action));
				}
			}
			if (component instanceof Container nested) {
				bind(nested, actionSink);
			}
		}
	}

	private static void setEnabledRecursively(Component component, boolean enabled) {
		component.setEnabled(enabled);
		if (component instanceof Container container) {
			for (Component child : container.getComponents()) {
				setEnabledRecursively(child, enabled);
			}
		}
	}

}
