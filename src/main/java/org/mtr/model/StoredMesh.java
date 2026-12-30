package org.mtr.model;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import org.joml.Matrix4f;
import org.jspecify.annotations.Nullable;

import java.util.function.Consumer;

import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;

/**
 * A mesh uploaded to the GPU once and drawn many times, with no texture of its own.
 *
 * <p>The data lives in a {@code GpuBuffer} and the number of indices has to be kept alongside it,
 * so the pair is wrapped here.</p>
 */
public final class StoredMesh {

	@Nullable
	private final GpuBuffer buffer;
	private final int indexCount;
	private final com.mojang.renderpearl.api.pipeline.PrimitiveTopology drawMode;

	private StoredMesh(com.mojang.renderpearl.api.pipeline.PrimitiveTopology drawMode, VertexFormat vertexFormat, Consumer<VertexConsumer> callback) {
		GpuBuffer builtBuffer = null;
		int builtIndexCount = 0;

		// An allocator of its own rather than the shared tesselator, for the reason given where the
		// models are built: the shared one hands out a builder over a single buffer, so meshes built
		// while another is part way through corrupt each other.
		try (final ByteBufferBuilder byteBufferBuilder = new ByteBufferBuilder(1536)) {
			final BufferBuilder bufferBuilder = new BufferBuilder(byteBufferBuilder, drawMode, vertexFormat);
			callback.accept(bufferBuilder);

			try (final MeshData meshData = bufferBuilder.build()) {
				if (meshData != null) {
					builtIndexCount = meshData.drawState().indexCount();
					builtBuffer = RenderSystem.getDevice().createBuffer(() -> "MTR stored mesh", GpuBuffer.USAGE_VERTEX, meshData.vertexBuffer());
				}
			}
		}

		this.buffer = builtBuffer;
		this.indexCount = builtIndexCount;
		this.drawMode = drawMode;
	}

	public static StoredMesh create(com.mojang.renderpearl.api.pipeline.PrimitiveTopology drawMode, VertexFormat vertexFormat, Consumer<VertexConsumer> callback) {
		return new StoredMesh(drawMode, vertexFormat, callback);
	}

	/**
	 * Releases the GPU resources backing this mesh.
	 */
	public void close() {
		if (buffer != null) {
			buffer.close();
		}
	}

	// Bind this mesh into a pass that already has its pipeline set, then draw it once with a
	// transform that has already been written. The transform arrives as a slice rather than as
	// matrices, because writing one maps a buffer and that cannot be done while a pass is open;
	// the caller writes the whole batch beforehand. The colour travels inside it, the global shader
	// colour the older code set no longer existing.
	public void draw(RenderPass renderPass, GpuBufferSlice transform) {
		if (buffer != null) {
			renderPass.setVertexBuffer(0, buffer.slice());
			final RenderSystem.AutoStorageIndexBuffer autoStorageIndexBuffer = RenderSystem.getSequentialBuffer(drawMode);
			renderPass.setIndexBuffer(autoStorageIndexBuffer.getBuffer(indexCount), autoStorageIndexBuffer.type());
			renderPass.setUniform("DynamicTransforms", transform);
			renderPass.drawIndexed(indexCount, 1, 0, 0, 0);
		}
	}
}
