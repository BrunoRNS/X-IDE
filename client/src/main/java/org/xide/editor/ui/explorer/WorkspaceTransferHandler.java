package org.xide.editor.ui.explorer;

import java.awt.datatransfer.DataFlavor;
import java.awt.datatransfer.Transferable;
import java.awt.datatransfer.UnsupportedFlavorException;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import javax.swing.JComponent;
import javax.swing.JTree;
import javax.swing.TransferHandler;
import javax.swing.tree.DefaultMutableTreeNode;
import javax.swing.tree.TreePath;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.xide.editor.service.WorkspaceFileSupport;

/**
 * Validates and performs workspace drag-and-drop operations.
 *
 * @since v1.1.0
 * @author BrunoRNS
 */
public final class WorkspaceTransferHandler extends TransferHandler {

	private static final long serialVersionUID = 1L;

	private static final Logger LOGGER = LoggerFactory.getLogger(WorkspaceTransferHandler.class);

	private static final DataFlavor WORKSPACE_PATH_FLAVOR = new DataFlavor(Path.class, "X-IDE workspace path");

	private final WorkspaceExplorer explorer;

	WorkspaceTransferHandler(WorkspaceExplorer explorer) {
		this.explorer = explorer;
	}

	@Override
	public int getSourceActions(JComponent component) {
		return MOVE;
	}

	@Override
	protected Transferable createTransferable(JComponent component) {
		WorkspaceEntry entry = explorer.selectedEntryForTransfer();
		if (entry == null || entry.path().equals(explorer.workspace())) {
			return null;
		}
		return new WorkspacePathTransferable(entry.path());
	}

	@Override
	public boolean canImport(TransferSupport support) {
		return dropPlan(support) != null;
	}

	@Override
	public boolean importData(TransferSupport support) {
		DropPlan plan = dropPlan(support);
		if (plan == null) {
			return false;
		}
		try {
			TransferSource localSource = plan.sources().stream().filter(TransferSource::move).findFirst().orElse(null);
			Path openFile = localSource == null ? null : explorer.moveHandler().beforeMove(localSource.path());
			for (TransferSource source : plan.sources()) {
				Path destination = plan.targetDirectory().resolve(source.path().getFileName());
				if (source.move()) {
					Files.move(source.path(), destination);
				}
				else {
					Files.copy(source.path(), destination);
				}
			}
			explorer.refreshAfterDrop(plan.targetDirectory());
			if (openFile != null) {
				if (localSource == null) {
					LOGGER.warn("Could not find the local source for the moved file {}", openFile);
				}
				else {
					explorer.moveHandler()
						.afterMove(localSource.path(), plan.targetDirectory().resolve(localSource.path().getFileName()),
								openFile);
				}
			}
			return true;
		}
		catch (IOException e) {
			LOGGER.error("Could not import files into the workspace", e);
			explorer.showTransferError(e.getMessage());
			return false;
		}
	}

	private DropPlan dropPlan(TransferSupport support) {
		if (!support.isDrop() || !(support.getDropLocation() instanceof JTree.DropLocation location)) {
			return null;
		}
		Path target = targetDirectory(location.getPath());
		if (target == null) {
			return null;
		}
		try {
			List<TransferSource> sources = transferSources(support.getTransferable());
			boolean move = support.isDataFlavorSupported(WORKSPACE_PATH_FLAVOR);
			Set<Path> names = new HashSet<>();
			for (TransferSource source : sources) {
				Path path = source.path().toAbsolutePath().normalize();
				if (move) {
					if (!explorer.validWorkspaceItem(path) || (Files.isDirectory(path) && target.startsWith(path))) {
						return null;
					}
				}
				else if (!Files.isRegularFile(path) || Files.isSymbolicLink(path) || !WorkspaceFileSupport
					.isAllowedSourceFile(path.getFileName().toString(), explorer.allowedLanguages())) {
					return null;
				}
				Path name = path.getFileName();
				if (name == null || !names.add(name) || Files.exists(target.resolve(name))) {
					return null;
				}
			}
			return sources.isEmpty() ? null : new DropPlan(sources, target);
		}
		catch (IOException | UnsupportedFlavorException e) {
			LOGGER.debug("Ignoring unsupported workspace drop", e);
			return null;
		}
	}

	private Path targetDirectory(TreePath path) {
		if (path == null) {
			return explorer.workspace();
		}
		Object value = ((DefaultMutableTreeNode) path.getLastPathComponent()).getUserObject();
		if (value instanceof WorkspaceEntry entry) {
			Path target = entry.directory() ? entry.path() : entry.path().getParent();
			return Files.isDirectory(target) ? target : null;
		}
		return explorer.workspace();
	}

	private List<TransferSource> transferSources(Transferable transferable)
			throws UnsupportedFlavorException, IOException {
		if (transferable.isDataFlavorSupported(WORKSPACE_PATH_FLAVOR)) {
			Path path = (Path) transferable.getTransferData(WORKSPACE_PATH_FLAVOR);
			return List.of(new TransferSource(path, true));
		}
		if (!transferable.isDataFlavorSupported(DataFlavor.javaFileListFlavor)) {
			return List.of();
		}
		List<?> files = (List<?>) transferable.getTransferData(DataFlavor.javaFileListFlavor);
		List<TransferSource> sources = new ArrayList<>();
		for (Object item : files) {
			if (!(item instanceof File file)) {
				return List.of();
			}
			sources.add(new TransferSource(file.toPath(), false));
		}
		return sources;
	}

	private record TransferSource(Path path, boolean move) {
	}

	private record DropPlan(List<TransferSource> sources, Path targetDirectory) {
	}

	private record WorkspacePathTransferable(Path path) implements Transferable {

		@Override
		public DataFlavor[] getTransferDataFlavors() {
			return new DataFlavor[] { WORKSPACE_PATH_FLAVOR, DataFlavor.javaFileListFlavor };
		}

		@Override
		public boolean isDataFlavorSupported(DataFlavor flavor) {
			return WORKSPACE_PATH_FLAVOR.equals(flavor) || DataFlavor.javaFileListFlavor.equals(flavor);
		}

		@Override
		public Object getTransferData(DataFlavor flavor) throws UnsupportedFlavorException {
			if (WORKSPACE_PATH_FLAVOR.equals(flavor)) {
				return path;
			}
			if (DataFlavor.javaFileListFlavor.equals(flavor)) {
				return List.of(path.toFile());
			}
			throw new UnsupportedFlavorException(flavor);
		}

	}

}
