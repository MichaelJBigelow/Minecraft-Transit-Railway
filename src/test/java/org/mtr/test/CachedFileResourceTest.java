package org.mtr.test;

import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mtr.cache.CachedFileResource;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.stream.Stream;

/**
 * Checks that a damaged cache file is replaced and never causes an exception for the caller.
 */
public final class CachedFileResourceTest {

	private static final byte[] GOOD = {1, 2, 3};
	private static final byte[] BAD = {1, 2};

	@TempDir
	private Path directory;

	@Test
	public void replacesDamagedFile() throws Exception {
		final Path path = Files.write(directory.resolve("tile"), BAD);
		final TestResource testResource = new TestResource(path, false);
		Assertions.assertFalse(Files.exists(path));

		waitAndGet(testResource);
		Assertions.assertNull(testResource.lastOldData);
		Assertions.assertArrayEquals(GOOD, Files.readAllBytes(path));
		assertFileCount(1);
	}

	@Test
	public void keepsGoodFile() throws Exception {
		final Path path = Files.write(directory.resolve("tile"), GOOD);
		waitAndGet(new TestResource(path, false));
		Assertions.assertArrayEquals(GOOD, Files.readAllBytes(path));
		assertFileCount(1);
	}

	@Test
	public void failedGenerationIsNotThrown() throws Exception {
		waitAndGet(new TestResource(directory.resolve("tile"), true));
		assertFileCount(0);
	}

	private void assertFileCount(int count) throws IOException {
		try (final Stream<Path> stream = Files.list(directory)) {
			Assertions.assertEquals(count, stream.count());
		}
	}

	private static void waitAndGet(TestResource testResource) throws InterruptedException {
		// Files are generated at most once every 100 ms
		Thread.sleep(150);
		testResource.get();
	}

	private static final class TestResource extends CachedFileResource {

		private final boolean failToGenerate;
		private byte @Nullable [] lastOldData;

		private TestResource(Path path, boolean failToGenerate) {
			super(path, 0);
			this.failToGenerate = failToGenerate;
		}

		@Override
		protected byte @Nullable [] generate(byte @Nullable [] oldData) {
			if (failToGenerate) {
				throw new IllegalStateException("Test");
			}
			lastOldData = oldData;
			return oldData == null ? GOOD : oldData;
		}

		@Override
		protected void dataUpdated(byte @Nullable [] data) {
			if (data != null && data.length != GOOD.length) {
				throw new IllegalArgumentException("Damaged");
			}
		}
	}
}
