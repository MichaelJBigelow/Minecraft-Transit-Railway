package org.mtr.test;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.mtr.packet.PacketBufferReceiver;
import org.mtr.packet.PacketChunkAssembler;

import java.nio.ByteBuffer;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;

/**
 * Checks that chunks with headers that no real sender would write can't use up memory, break other packets or stay around.
 */
public final class PacketChunkAssemblerTest {

	private static final int MAX_PENDING_CHUNKS = 8;

	private final AtomicInteger completed = new AtomicInteger();
	private final PacketChunkAssembler assembler = new PacketChunkAssembler(MAX_PENDING_CHUNKS);

	@Test
	public void acceptsChunksInAnyOrder() {
		assembler.receive(chunk(1, 1, 2, 20), this::fail);
		assembler.receive(chunk(1, 0, 2, 10), receiver -> {
			Assertions.assertEquals(10, receiver.readInt());
			Assertions.assertEquals(20, receiver.readInt());
			completed.incrementAndGet();
		});
		Assertions.assertEquals(1, completed.get());
	}

	@Test
	public void rejectsImpossibleCountsAndIndexes() {
		assembler.receive(chunk(1, 0, 0), this::fail);
		assembler.receive(chunk(2, 0, -1), this::fail);
		assembler.receive(chunk(3, 0, Integer.MAX_VALUE), this::fail);
		assembler.receive(chunk(4, 0, MAX_PENDING_CHUNKS + 1), this::fail);
		assembler.receive(chunk(5, -1, 2), this::fail);
		assembler.receive(chunk(6, 2, 2), this::fail);
		assembler.receive(new byte[15], this::fail);
		assembler.receive(new byte[0x8000], this::fail);
		assertWholeLimitIsAvailable();
	}

	@Test
	public void dropsPacketWithRepeatedOrMismatchedChunk() {
		assembler.receive(chunk(1, 0, 2), this::fail);
		assembler.receive(chunk(1, 0, 2), this::fail);
		assembler.receive(chunk(2, 0, 2), this::fail);
		assembler.receive(chunk(2, 1, 3), this::fail);
		assembler.receive(chunk(3, 0, 2), this::fail);
		assembler.receive(chunk(3, 5, 2), this::fail);
		assertWholeLimitIsAvailable();
	}

	@Test
	public void limitsAllPendingPacketsTogether() {
		for (int i = 0; i < MAX_PENDING_CHUNKS / 2; i++) {
			assembler.receive(chunk(i, 0, 2), this::fail);
		}
		assembler.receive(chunk(100, 0, 1), this::fail);

		// Finishing one packet makes room again
		assembler.receive(chunk(0, 1, 2), receiver -> completed.incrementAndGet());
		assembler.receive(chunk(101, 0, 1), receiver -> completed.incrementAndGet());
		Assertions.assertEquals(2, completed.get());
	}

	@Test
	public void forgetsPacketThatFailsToRead() {
		final Consumer<PacketBufferReceiver> onComplete = receiver -> {
			throw new IllegalStateException();
		};
		Assertions.assertThrows(IllegalStateException.class, () -> assembler.receive(chunk(1, 0, 1), onComplete));
		assertWholeLimitIsAvailable();
	}

	@Test
	public void rejectsLengthsLongerThanThePacket() {
		for (final int length : new int[]{Integer.MAX_VALUE, 3, -1}) {
			// Only 4 bytes come after the length, which is enough for 2 characters
			assembler.receive(chunk(1, 0, 1, length, 0), receiver -> {
				Assertions.assertThrows(IllegalArgumentException.class, receiver::readString);
				completed.incrementAndGet();
			});
		}
		Assertions.assertEquals(3, completed.get());

		assembler.receive(chunk(1, 0, 1, 2, 'a' << 16 | 'b'), receiver -> Assertions.assertEquals("ab", receiver.readString()));
		// The elements can also be in the next chunk
		assembler.receive(chunk(2, 0, 2, 2), this::fail);
		assembler.receive(chunk(2, 1, 2, 'a' << 16 | 'b'), receiver -> {
			Assertions.assertEquals("ab", receiver.readString());
			completed.incrementAndGet();
		});
		Assertions.assertEquals(4, completed.get());
	}

	private void assertWholeLimitIsAvailable() {
		final int oldCompleted = completed.get();
		for (int i = 0; i < MAX_PENDING_CHUNKS; i++) {
			assembler.receive(chunk(1000, i, MAX_PENDING_CHUNKS), receiver -> completed.incrementAndGet());
		}
		Assertions.assertEquals(oldCompleted + 1, completed.get(), "dropped packets still count towards the limit");
	}

	private void fail(PacketBufferReceiver packetBufferReceiver) {
		Assertions.fail("the packet should not have been completed");
	}

	private static byte[] chunk(long id, int index, int count, int... values) {
		final ByteBuffer byteBuffer = ByteBuffer.allocate(16 + values.length * Integer.BYTES).putLong(id).putInt(index).putInt(count);
		for (final int value : values) {
			byteBuffer.putInt(value);
		}
		return byteBuffer.array();
	}
}
