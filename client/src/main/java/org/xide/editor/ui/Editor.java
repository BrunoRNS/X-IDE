package org.xide.editor.ui;

import java.io.IOException;

import javax.swing.JPanel;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.xide.editor.service.Folder;

import io.simpleide.api.SimpleEditor;
import io.simpleide.ui.treefile.SimpleIDEFile;
import io.simpleide.ui.treefile.Tree;
import io.simpleide.ui.treefile.TreeFileFactory;

public class Editor extends JPanel {

	private static final long serialVersionUID = 1L;

	private static final Logger LOGGER = LoggerFactory.getLogger(Editor.class);

	private volatile Folder folder;

	private Tree tree;

	private SimpleEditor simpleEditor;

	public Editor() {
		super();
		folder = new Folder();
		try {
			tree = TreeFileFactory.createDirectory(folder.getTempFolder());
			add(tree);
			confiureShowEditor();
		}
		catch (IOException e) {
			LOGGER.error("Error creating tree for temp folder", e);
			e.printStackTrace();
		}

	}

	private void openFile(SimpleIDEFile file) {
		try {
			simpleEditor = SimpleEditor.open(file.getPath());
			add(simpleEditor.component());
			simpleEditor.startLanguageServer().thenAccept(client -> {
				LOGGER.info("LSP conectado: {}", client);
			}).exceptionally(error -> {
				LOGGER.error("Falha ao iniciar LSP", error);
				return null;
			});

		}
		catch (Exception e) {
			LOGGER.error("Error opening file: " + file.getPath(), e);
			e.printStackTrace();
		}
	}

	private void confiureShowEditor() {
		tree.addTreeSelectionListener(e -> {
			Object object = tree.getLastSelectedPathComponent();
			if (object instanceof SimpleIDEFile file) {
				openFile(file);
			}
		});
	}

}
