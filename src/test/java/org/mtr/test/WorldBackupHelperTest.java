package org.mtr.test;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mtr.tool.WorldBackupHelper;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.stream.Stream;

/**
 * Checks that restoring a backup replaces the whole world, and that the world survives if it can't be done.
 */
public final class WorldBackupHelperTest {

	@TempDir
	private Path directory;

	@Test
	public void replacesWorld() throws IOException {
		final Path world = createWorld("world", "new");
		Files.writeString(world.resolve("only-in-world.txt"), "extra");
		final Path backup = createWorld("backup", "old");

		WorldBackupHelper.restore(world, backup);

		Assertions.assertEquals("old", Files.readString(world.resolve("region/data.txt")));
		Assertions.assertFalse(Files.exists(world.resolve("only-in-world.txt")));
		Assertions.assertEquals("old", Files.readString(backup.resolve("region/data.txt")));
		assertNothingLeftBehind();
	}

	@Test
	public void rejectsSameOrNestedDirectories() throws IOException {
		final Path world = createWorld("world", "new");
		final Path backup = createWorld("world/backup", "old");

		Assertions.assertFalse(WorldBackupHelper.areSeparate(world, world));
		Assertions.assertFalse(WorldBackupHelper.areSeparate(world, directory.resolve("other/../world").normalize()));
		Assertions.assertFalse(WorldBackupHelper.areSeparate(world, backup));
		Assertions.assertFalse(WorldBackupHelper.areSeparate(backup, world));
		Assertions.assertTrue(WorldBackupHelper.areSeparate(world, createWorld("world-2", "old")));

		Assertions.assertThrows(IOException.class, () -> WorldBackupHelper.restore(world, backup));
		Assertions.assertEquals("new", Files.readString(world.resolve("region/data.txt")));
	}

	@Test
	public void rejectsNestedDirectoriesBehindLinks() throws IOException {
		final Path world = createWorld("world", "new");
		createWorld("world/backup", "old");
		final Path link;
		try {
			link = Files.createSymbolicLink(directory.resolve("link"), world.resolve("backup"));
		} catch (IOException | UnsupportedOperationException e) {
			return; // Not every system allows links
		}
		Assertions.assertFalse(WorldBackupHelper.areSeparate(world, link));
	}

	@Test
	public void keepsWorldIfBackupCannotBeCopied() throws IOException {
		final Path world = createWorld("world", "new");
		final Path backup = Files.writeString(directory.resolve("backup"), "not a directory");

		Assertions.assertThrows(Exception.class, () -> WorldBackupHelper.restore(world, backup));
		Assertions.assertEquals("new", Files.readString(world.resolve("region/data.txt")));
		assertNothingLeftBehind();
	}

	@Test
	public void runsScheduledRestoreOnce() throws IOException {
		final Path world = createWorld("world", "new");
		Assertions.assertFalse(WorldBackupHelper.isPending());
		WorldBackupHelper.schedule(world, createWorld("backup", "old"));
		Assertions.assertTrue(WorldBackupHelper.isPending());
		Assertions.assertEquals("new", Files.readString(world.resolve("region/data.txt")));

		WorldBackupHelper.runScheduled();
		Assertions.assertFalse(WorldBackupHelper.isPending());
		Assertions.assertEquals("old", Files.readString(world.resolve("region/data.txt")));

		Files.writeString(world.resolve("region/data.txt"), "newer");
		WorldBackupHelper.runScheduled();
		Assertions.assertEquals("newer", Files.readString(world.resolve("region/data.txt")));
	}

	private Path createWorld(String name, String content) throws IOException {
		final Path world = directory.resolve(name);
		Files.createDirectories(world.resolve("region"));
		Files.writeString(world.resolve("region/data.txt"), content);
		return world;
	}

	private void assertNothingLeftBehind() throws IOException {
		try (final Stream<Path> stream = Files.list(directory)) {
			Assertions.assertEquals(2, stream.count());
		}
	}
}
