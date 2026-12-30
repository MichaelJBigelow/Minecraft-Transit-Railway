package org.mtr.render;

//? if >= 26.4 {
/*import com.mojang.blaze3d.vertex.PoseStack;
import gg.essential.universal.UGraphics;
import gg.essential.universal.render.*;
import gg.essential.universal.vertex.UBufferBuilder;
import gg.essential.universal.vertex.UBuiltBuffer;
import kotlin.Pair;
import org.joml.Matrix4f;
import org.jspecify.annotations.Nullable;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.ObjectArrayList;

import java.util.function.Consumer;

// An image with depth that three dimensional previews are drawn into before being placed in a menu.
// Menus themselves have no depth buffer from 26.4, so nothing in them can hide what is behind it.
public final class PreviewTarget {

	private final int width;
	private final int height;
	private final UGpuTexture colorTexture;
	private final UGpuTexture depthTexture;
	private final UGpuTextureView colorTextureView;
	private final UGpuTextureView depthTextureView;

	private static final float FIELD_OF_VIEW = (float) Math.toRadians(60);
	private static final float NEAR_PLANE = 0.01F;
	private static final float FAR_PLANE = 1000;

	private static final URenderPipeline COLOR_PIPELINE = createPipeline("mtr:preview_color", UGraphics.CommonVertexFormats.POSITION_COLOR);
	private static final URenderPipeline TEXTURE_PIPELINE = createPipeline("mtr:preview_texture", UGraphics.CommonVertexFormats.POSITION_TEXTURE_COLOR);

	private PreviewTarget(int width, int height) {
		this.width = width;
		this.height = height;
		final UGpuTexture.Usage usage = UGpuTexture.Usage.Companion.getRENDER_ATTACHMENT().plus(UGpuTexture.Usage.Companion.getTEXTURE_BINDING());
		colorTexture = UGraphics.getDevice().createTexture("MTR preview color", usage, UGpuFormat.Companion.getDEFAULT_RGBA(), width, height, 1);
		depthTexture = UGraphics.getDevice().createTexture("MTR preview depth", usage, UGpuFormat.Companion.getDEFAULT_DEPTH(), width, height, 1);
		colorTextureView = UGraphics.getDevice().createTextureView(colorTexture, 0, 1);
		depthTextureView = UGraphics.getDevice().createTextureView(depthTexture, 0, 1);
	}

	// Returns the given target if it still has the right size, or a new one in its place.
	public static PreviewTarget resize(@Nullable PreviewTarget previewTarget, int width, int height) {
		if (previewTarget != null) {
			if (previewTarget.width == width && previewTarget.height == height) {
				return previewTarget;
			}
			previewTarget.close();
		}
		return new PreviewTarget(width, height);
	}

	// Draws everything the callback draws, as seen from the origin. Must be called while a menu is being
	// drawn, which is before any of it is on the screen.
	public UGpuTextureView draw(PoseStack matrixStack, Consumer<PoseStack> callback) {
		final ObjectArrayList<GuiBufferSource.Batch> batches = GuiBufferSource.capture(() -> callback.accept(matrixStack));

		// Nothing can be uploaded once the render pass is open
		final ObjectArrayList<UGpuBuffer> vertexBuffers = new ObjectArrayList<>();
		int maxVertexCount = 0;
		for (final GuiBufferSource.Batch batch : batches) {
			final UBufferBuilder bufferBuilder = UBufferBuilder.create(UGraphics.DrawMode.QUADS, batch.textureView() == null ? UGraphics.CommonVertexFormats.POSITION_COLOR : UGraphics.CommonVertexFormats.POSITION_TEXTURE_COLOR);
			batch.write(bufferBuilder, 1);
			try (final UBuiltBuffer builtBuffer = bufferBuilder.build()) {
				vertexBuffers.add(UGraphics.getDevice().createBuffer(UGpuBuffer.Usage.Companion.getVERTEX(), builtBuffer.toByteBuffer()));
			} catch (Exception e) {
				throw new IllegalStateException("Failed to build preview", e);
			}
			maxVertexCount = Math.max(maxVertexCount, batch.getVertexCount());
		}

		// One index buffer that is long enough for every batch
		final Pair<UGpuBuffer, URenderPass.IndexType> indexBuffer = maxVertexCount == 0 ? null : SharedIndexBuffers.INSTANCE.getQuads().invoke(maxVertexCount);

		try (final URenderPass renderPass = UGraphics.getDevice().createRenderPass(new URenderPassDescriptor(() -> "MTR preview")
			.withColorAttachment(colorTextureView, new URenderPassDescriptor.ClearColor(0, 0, 0, 1))
			.withDepthAttachment(depthTextureView, 1D)
		)) {
			renderPass.projectionMatrix(new Matrix4f().perspective(FIELD_OF_VIEW, (float) width / height, NEAR_PLANE, FAR_PLANE, UGraphics.getDevice().getInfo().isZZeroToOne()).get(new float[16]));
			for (int i = 0; i < batches.size(); i++) {
				final GuiBufferSource.Batch batch = batches.get(i);
				renderPass.pipeline(batch.textureView() == null ? COLOR_PIPELINE : TEXTURE_PIPELINE);
				renderPass.vertexBuffer(0, vertexBuffers.get(i).slice(0, vertexBuffers.get(i).getSize()));
				renderPass.indexBuffer(indexBuffer.getFirst(), indexBuffer.getSecond());
				if (batch.textureView() != null) {
					renderPass.texture("Sampler0", batch.textureView(), batch.sampler());
				}
				renderPass.drawIndexed(batch.getVertexCount() / 4 * 6, 1, 0, 0, 0);
			}
		} catch (Exception e) {
			throw new IllegalStateException("Failed to draw preview", e);
		}

		for (final UGpuBuffer vertexBuffer : vertexBuffers) {
			close(vertexBuffer);
		}
		return colorTextureView;
	}

	private void close() {
		close(colorTextureView);
		close(depthTextureView);
		close(colorTexture);
		close(depthTexture);
	}

	private static void close(AutoCloseable closeable) {
		try {
			closeable.close();
		} catch (Exception e) {
			throw new IllegalStateException("Failed to release preview", e);
		}
	}

	private static URenderPipeline createPipeline(String id, UGraphics.CommonVertexFormats commonVertexFormats) {
		final URenderPipeline.Builder builder = URenderPipeline.Companion.builderWithDefaultShader(id, UGraphics.DrawMode.QUADS, commonVertexFormats);
		builder.setDepthTest(URenderPipeline.DepthTest.LessOrEqual);
		builder.setCulling(true);
		// The image stays opaque where translucent textures are drawn
		builder.setColorMask(new Pair<>(true, false));
		return builder.build();
	}
}
*///? }
