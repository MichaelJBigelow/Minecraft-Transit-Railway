package org.mtr.packet;

import io.netty.buffer.ByteBuf;

/**
 * Reads the values of a packet that has been put back together by {@link PacketChunkAssembler}.
 */
public final class PacketBufferReceiver {

	private int readIndex;
	private final ByteBuf[] byteBufArray;
	/**
	 * For each chunk, the total number of bytes in the chunks after it.
	 */
	private final long[] bytesAfterChunk;

	PacketBufferReceiver(ByteBuf[] byteBufArray) {
		this.byteBufArray = byteBufArray;
		bytesAfterChunk = new long[byteBufArray.length];
		for (int i = byteBufArray.length - 2; i >= 0; i--) {
			bytesAfterChunk[i] = bytesAfterChunk[i + 1] + byteBufArray[i + 1].readableBytes();
		}
	}

	public boolean readBoolean() {
		read();
		return byteBufArray[readIndex].readBoolean();
	}

	public char readChar() {
		read();
		return byteBufArray[readIndex].readChar();
	}

	public int readInt() {
		read();
		return byteBufArray[readIndex].readInt();
	}

	public float readFloat() {
		read();
		return byteBufArray[readIndex].readFloat();
	}

	public long readLong() {
		read();
		return byteBufArray[readIndex].readLong();
	}

	public double readDouble() {
		read();
		return byteBufArray[readIndex].readDouble();
	}

	/**
	 * Reads the length of a list that comes next in the packet. Always use this before creating an array or a list with a size from the packet.
	 *
	 * @param minElementBytes the least number of bytes that each element takes up in the packet
	 * @throws IllegalArgumentException if the rest of the packet is too short for that many elements
	 */
	public int readLength(int minElementBytes) {
		final int length = readInt();
		final long remainingBytes = byteBufArray[readIndex].readableBytes() + bytesAfterChunk[readIndex];
		if (length < 0 || (long) length * minElementBytes > remainingBytes) {
			throw new IllegalArgumentException(String.format("Invalid length %s in a packet with %s bytes left", length, remainingBytes));
		}
		return length;
	}

	public String readString() {
		final int stringLength = readLength(Character.BYTES);
		final char[] characters = new char[stringLength];
		for (int i = 0; i < stringLength; i++) {
			characters[i] = readChar();
			// For some reason, when switching between packet chunks while reading a string, there can be a null character at the end of the first chunk
			if (characters[i] == 0 && readIndex + 1 < byteBufArray.length && byteBufArray[readIndex].readableBytes() == 0) {
				i--;
				readIndex++;
			}
		}
		return new String(characters);
	}

	private void read() {
		if (byteBufArray[readIndex].readableBytes() == 0) {
			readIndex++;
		}
	}
}
