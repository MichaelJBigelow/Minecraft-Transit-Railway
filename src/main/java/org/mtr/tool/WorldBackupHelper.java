package org.mtr.tool;

import org.apache.commons.io.FileUtils;
import org.jspecify.annotations.Nullable;
import org.mtr.MTR;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Replaces a world with a backup. The world can only be replaced once the server has stopped using it,
 * so {@link #schedule(Path, Path)} remembers what to do and {@link #runScheduled()} does it later.
 */
public final class WorldBackupHelper {

	@Nullable
	private static volatile Runnable scheduledRestore;

	/**
	 * @return if neither directory is the same as the other one or inside it
	 */
	public static boolean areSeparate(Path directory1, Path directory2) throws IOException {
		final Path realDirectory1 = directory1.toRealPath();
		final Path realDirectory2 = directory2.toRealPath();
		return !realDirectory1.startsWith(realDirectory2) && !realDirectory2.startsWith(realDirectory1);
	}

	public static void schedule(Path worldDirectory, Path backupDirectory) {
		scheduledRestore = () -> {
			try {
				MTR.LOGGER.info("Restoring world backup from [{}] to [{}]", backupDirectory, worldDirectory);
				restore(worldDirectory, backupDirectory);
				MTR.LOGGER.info("Restoring world backup complete");
			} catch (Exception e) {
				MTR.LOGGER.error("Failed to restore world backup from [{}] to [{}]", backupDirectory, worldDirectory, e);
			}
		};
	}

	/**
	 * Must only be called after the server has stopped.
	 */
	public static void runScheduled() {
		final Runnable restore = scheduledRestore;
		if (restore != null) {
			try {
				restore.run();
			} finally {
				scheduledRestore = null;
			}
		}
	}

	/**
	 * @return if a world still has to be restored or is being restored right now
	 */
	public static boolean isPending() {
		return scheduledRestore != null;
	}

	/**
	 * Copies the backup next to the world before touching the world. If anything goes wrong, the world is left as it was.
	 */
	public static void restore(Path worldDirectory, Path backupDirectory) throws IOException {
		if (!areSeparate(worldDirectory, backupDirectory)) {
			throw new IOException("The world and backup directories must be separate");
		}

		final Path realWorldDirectory = worldDirectory.toRealPath();
		final String temporaryName = realWorldDirectory.getFileName() + "-" + MTR.randomString();
		final Path newWorldDirectory = realWorldDirectory.resolveSibling(temporaryName + "-new");
		final Path oldWorldDirectory = realWorldDirectory.resolveSibling(temporaryName + "-old");

		try {
			FileUtils.copyDirectory(backupDirectory.toFile(), newWorldDirectory.toFile());
			Files.move(realWorldDirectory, oldWorldDirectory);
			try {
				Files.move(newWorldDirectory, realWorldDirectory);
			} catch (IOException e) {
				Files.move(oldWorldDirectory, realWorldDirectory);
				throw e;
			}
		} finally {
			// Already moved away if everything went well
			FileUtils.deleteQuietly(newWorldDirectory.toFile());
		}

		try {
			FileUtils.deleteDirectory(oldWorldDirectory.toFile());
		} catch (IOException e) {
			MTR.LOGGER.warn("The backup was restored, but the replaced world could not be deleted from [{}]", oldWorldDirectory, e);
		}
	}

	private WorldBackupHelper() {
	}
}
