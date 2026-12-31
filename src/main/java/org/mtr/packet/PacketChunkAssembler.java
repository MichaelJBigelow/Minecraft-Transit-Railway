package org.mtr.packet;

import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import io.netty.channel.Channel;
import io.netty.util.AttributeKey;
import org.jspecify.annotations.Nullable;
import org.mtr.MTR;
import org.mtr.libraries.it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;

import java.util.function.Consumer;

/**
 * Puts the chunks written by {@link PacketBufferSender} back together, for one connection.
 *
 * <p>The chunk headers come from the other side, so nothing in them can be trusted: a packet with a header that makes no sense is dropped, and the number of chunks that can be waiting at once is limited.
 * Each connection has its own assembler, which is stored in the connection's channel and goes away with it.</p>
 */
public final class PacketChunkAssembler {

	private int pendingChunks;
	private boolean loggedWarning;
	private final int maxPendingChunks;
	private final Long2ObjectOpenHashMap<PendingPacket> pendingPackets = new Long2ObjectOpenHashMap<>();

	/**
	 * About 16 MB, which is far more than any packet that a player sends to a server.
	 */
	public static final int MAX_PENDING_CHUNKS_SERVER = 0x200;
	/**
	 * About 1 GB. A server sends all the railway data of a world to its players in a single packet, so this is only a safeguard.
	 */
	public static final int MAX_PENDING_CHUNKS_CLIENT = 0x8000;
	private static final AttributeKey<PacketChunkAssembler> ATTRIBUTE_KEY = AttributeKey.valueOf(PacketChunkAssembler.class, "assembler");

	public PacketChunkAssembler(int maxPendingChunks) {
		this.maxPendingChunks = maxPendingChunks;
	}

	/**
	 * Handles one chunk. This isn't thread safe, so it must always be called from the same thread for a connection.
	 *
	 * @param onComplete called with the whole packet if this was the last missing chunk
	 */
	public void receive(byte[] bytes, Consumer<PacketBufferReceiver> onComplete) {
		if (bytes.length < PacketBufferSender.HEADER_BYTES || bytes.length > PacketBufferSender.MAX_CHUNK_BYTES) {
			logWarning("chunk size", bytes.length);
			return;
		}

		final ByteBuf byteBuf = Unpooled.wrappedBuffer(bytes);
		final long id = byteBuf.readLong();
		final int index = byteBuf.readInt();
		final int count = byteBuf.readInt();
		final PendingPacket existingPendingPacket = pendingPackets.get(id);

		if (index < 0 || index >= count) {
			drop(id, existingPendingPacket);
			logWarning("chunk index", index);
			return;
		}

		final PendingPacket pendingPacket;
		if (existingPendingPacket == null) {
			if (count > maxPendingChunks - pendingChunks) {
				logWarning("chunk count", count);
				return;
			}
			pendingPacket = new PendingPacket(count);
			pendingPackets.put(id, pendingPacket);
			pendingChunks += count;
		} else {
			if (count != existingPendingPacket.chunks.length || existingPendingPacket.chunks[index] != null) {
				drop(id, existingPendingPacket);
				logWarning("repeated or mismatched chunk", index);
				return;
			}
			pendingPacket = existingPendingPacket;
		}

		pendingPacket.chunks[index] = byteBuf;
		pendingPacket.receivedCount++;

		if (pendingPacket.receivedCount == count) {
			// Remove the packet first, so that it doesn't stay around if reading it fails
			drop(id, pendingPacket);
			onComplete.accept(new PacketBufferReceiver(pendingPacket.chunks));
		}
	}

	private void drop(long id, @Nullable PendingPacket pendingPacket) {
		if (pendingPacket != null) {
			pendingPackets.remove(id);
			pendingChunks -= pendingPacket.chunks.length;
		}
	}

	/**
	 * Only logs once per connection, otherwise a client could fill up the server's log.
	 */
	private void logWarning(String reason, int value) {
		if (!loggedWarning) {
			loggedWarning = true;
			MTR.LOGGER.warn("Dropped a malformed packet: invalid {} [{}]; further malformed packets from this connection will not be logged", reason, value);
		}
	}

	/**
	 * @return the assembler of a connection, creating it if this is the first chunk of the connection
	 */
	public static PacketChunkAssembler get(Channel channel, int maxPendingChunks) {
		final PacketChunkAssembler existingPacketChunkAssembler = channel.attr(ATTRIBUTE_KEY).get();
		if (existingPacketChunkAssembler != null) {
			return existingPacketChunkAssembler;
		}

		final PacketChunkAssembler newPacketChunkAssembler = new PacketChunkAssembler(maxPendingChunks);
		final PacketChunkAssembler previousPacketChunkAssembler = channel.attr(ATTRIBUTE_KEY).setIfAbsent(newPacketChunkAssembler);
		return previousPacketChunkAssembler == null ? newPacketChunkAssembler : previousPacketChunkAssembler;
	}

	private static class PendingPacket {

		private int receivedCount;
		private final ByteBuf[] chunks;

		private PendingPacket(int count) {
			chunks = new ByteBuf[count];
		}
	}
}
