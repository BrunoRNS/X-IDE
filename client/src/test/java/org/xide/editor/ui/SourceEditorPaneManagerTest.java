package org.xide.editor.ui;

import java.awt.Component;
import java.awt.Container;
import java.nio.file.Files;
import java.nio.file.Path;

import javax.swing.JLabel;
import javax.swing.JTabbedPane;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import org.assertj.swing.edt.GuiActionRunner;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Verifies that the source pane delegates file tabs to SIMPLE-IDE's editor manager.
 */
class SourceEditorPaneManagerTest {

	@TempDir
	Path directory;

	@Test
	void showsTheXideWelcomeScreenWhenNoTabsAreOpen() {
		SourceEditorPane pane = GuiActionRunner.execute(() -> {
			return new SourceEditorPane();
		});

		try {
			JTabbedPane tabs = GuiActionRunner.execute(() -> {
				return (JTabbedPane) pane.getComponent(0);
			});
			assertThat(GuiActionRunner.execute(() -> {
				return tabs.getTabCount();
			})).isEqualTo(1);
			assertThat(GuiActionRunner.execute(() -> {
				return tabs.getTitleAt(0);
			})).isEqualTo("Welcome");
			assertThat(GuiActionRunner.execute(() -> {
				return hasLabel(tabs.getComponentAt(0), "Welcome to editor of X-IDE");
			})).isTrue();
		}
		finally {
			GuiActionRunner.execute(pane::closeEditor);
		}
	}

	@Test
	void opensAndSelectsFilesInManagedTabs() throws Exception {
		Path firstFile = Files.writeString(directory.resolve("first.txt"), "first");
		Path secondFile = Files.writeString(directory.resolve("second.txt"), "second");
		SourceEditorPane pane = GuiActionRunner.execute(() -> {
			return new SourceEditorPane();
		});

		try {
			GuiActionRunner.execute(() -> {
				pane.open(firstFile);
				pane.open(secondFile);
			});
			await().until(() -> pane.hasEditableSource());
			assertThat(pane.currentSource().path()).isEqualTo(secondFile);

			JTabbedPane tabs = GuiActionRunner.execute(() -> {
				return (JTabbedPane) pane.getComponent(0);
			});
			assertThat(GuiActionRunner.execute(() -> {
				return tabs.getTabCount();
			})).isEqualTo(2);

			GuiActionRunner.execute(() -> pane.open(firstFile));
			await().until(() -> pane.hasEditableSource());
			assertThat(pane.currentSource().path()).isEqualTo(firstFile);
			assertThat(GuiActionRunner.execute(() -> {
				return tabs.getTabCount();
			})).isEqualTo(2);
		}
		finally {
			GuiActionRunner.execute(pane::closeEditor);
		}
	}

	private static boolean hasLabel(Component component, String text) {
		if (component instanceof JLabel label && text.equals(label.getText())) {
			return true;
		}
		if (component instanceof Container container) {
			for (Component child : container.getComponents()) {
				if (hasLabel(child, text)) {
					return true;
				}
			}
		}
		return false;
	}

}
