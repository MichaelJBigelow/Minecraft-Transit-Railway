package org.mtr.render;

//? if >= 26.4 {
/*import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.util.FormattedCharSequence;
import org.jspecify.annotations.Nullable;
import org.mtr.data.IGui;
import org.mtr.libraries.it.unimi.dsi.fastutil.floats.FloatArrayList;
import org.mtr.libraries.it.unimi.dsi.fastutil.ints.IntArrayList;

import java.util.function.Consumer;

// Stands in for the buffer source the game used to have. From 26.4 nothing is written into a shared
// buffer while the world is drawn: geometry is submitted beforehand, and the game builds, sorts and
// draws every submission itself, including through its order independent transparency. A replacement
// in the Stonecutter script points the renderers here, so they read the same on every version.
//
// One exists only while the game is accepting submissions, which is also the only time anything may
// be drawn into the world. While a menu is being drawn, GuiBufferSource takes its place. Render thread
// only.
public class SubmitBufferSource {

	// Solid geometry is drawn in this order. Text comes last so that it wins where it lies exactly on
	// the surface behind it, as it did when everything was drawn in the order it was written.
	private static final int TEXT_ORDER = 2;
	// Scales positions towards the camera, which brings them forwards without moving them on screen.
	private static final float TOWARDS_CAMERA_SCALE = 1 - 1F / 4096;
	private static final int NEARLY_OPAQUE_ALPHA = 0xFE;

	@Nullable
	private static SubmitBufferSource current;

	public final SubmitNodeCollector submitNodeCollector;
	public final CameraRenderState cameraRenderState;
	private boolean hasTranslucentGeometry;

	protected SubmitBufferSource(SubmitNodeCollector submitNodeCollector, CameraRenderState cameraRenderState) {
		this.submitNodeCollector = submitNodeCollector;
		this.cameraRenderState = cameraRenderState;
	}

	// Makes a buffer source available for the length of the callback.
	public static void use(SubmitNodeCollector submitNodeCollector, CameraRenderState cameraRenderState, Consumer<SubmitBufferSource> callback) {
		final SubmitBufferSource previous = current;
		current = new SubmitBufferSource(submitNodeCollector, cameraRenderState);
		try {
			callback.accept(current);
		} finally {
			current = previous;
		}
	}

	public static SubmitBufferSource getCurrent() {
		if (current == null) {
			throw new IllegalStateException("Nothing can be drawn right now");
		}
		return current;
	}

	static void setCurrent(@Nullable SubmitBufferSource submitBufferSource) {
		current = submitBufferSource;
	}

	// For geometry that is written straight away. The vertices are kept until the game asks for them,
	// so prefer submitting a callback where there is a lot to draw.
	public VertexConsumer getBuffer(RenderType renderLayer) {
		final RecordingVertexConsumer recordingVertexConsumer = new RecordingVertexConsumer();
		hasTranslucentGeometry = hasTranslucentGeometry || renderLayer.hasBlending();
		submit(0, renderLayer, recordingVertexConsumer::replay);
		return recordingVertexConsumer;
	}

	// For geometry that is written when the game asks for it, later in the same frame. The callback
	// must not submit anything itself.
	public void submit(int order, RenderType renderLayer, Consumer<VertexConsumer> callback) {
		submitNodeCollector.order(order).submitCustomGeometry(new PoseStack(), renderLayer, (pose, vertexConsumer) -> callback.accept(vertexConsumer));
	}

	public void submitText(PoseStack matrixStack, FormattedCharSequence text, float x, float y, int color, boolean shadow, int light) {
		matrixStack.pushPose();
		int newColor = color;

		// The game draws opaque text along with the solid geometry, so text lying on a translucent
		// surface would be painted over by it. Being very slightly see-through sends the text to the
		// translucent stage instead, and being very slightly closer keeps it in front there, where
		// surfaces at the same depth are blended regardless of the order they were submitted in.
		if (hasTranslucentGeometry) {
			matrixStack.last().pose().scaleLocal(TOWARDS_CAMERA_SCALE);
			newColor = Math.min(color >>> 24, NEARLY_OPAQUE_ALPHA) << 24 | color & 0xFFFFFF;
		}

		submitNodeCollector.order(TEXT_ORDER).submitText(matrixStack, x, y, text, shadow, Font.DisplayMode.NORMAL, light, newColor, 0, 0);
		matrixStack.popPose();
	}

	// Marks a point that everything written so far has to be drawn before. There is nothing to do in the
	// world, where submissions are never held back and the game decides the order itself.
	public void endBatch() {
	}

	// Remembers vertices along with a sensible value for everything the caller leaves out, because a
	// vertex that lacks part of what its layer reads is refused.
	static final class RecordingVertexConsumer implements VertexConsumer {

		static final int FLOATS_PER_VERTEX = 8;
		static final int INTS_PER_VERTEX = 3;

		// Position, texture coordinates, normal
		final FloatArrayList floats = new FloatArrayList();
		// Colour, overlay, light
		final IntArrayList ints = new IntArrayList();

		private void replay(VertexConsumer vertexConsumer) {
			for (int i = 0; i < ints.size() / INTS_PER_VERTEX; i++) {
				final int j = i * FLOATS_PER_VERTEX;
				final int k = i * INTS_PER_VERTEX;
				vertexConsumer.addVertex(
					floats.getFloat(j), floats.getFloat(j + 1), floats.getFloat(j + 2),
					ints.getInt(k),
					floats.getFloat(j + 3), floats.getFloat(j + 4),
					ints.getInt(k + 1),
					ints.getInt(k + 2),
					floats.getFloat(j + 5), floats.getFloat(j + 6), floats.getFloat(j + 7)
				);
			}
		}

		@Override
		public VertexConsumer addVertex(float x, float y, float z) {
			floats.add(x);
			floats.add(y);
			floats.add(z);
			floats.add(0);
			floats.add(0);
			floats.add(0);
			floats.add(1);
			floats.add(0);
			ints.add(IGui.ARGB_WHITE);
			ints.add(OverlayTexture.NO_OVERLAY);
			ints.add(IGui.DEFAULT_LIGHT);
			return this;
		}

		@Override
		public VertexConsumer setColor(int red, int green, int blue, int alpha) {
			return setColor((alpha & 0xFF) << 24 | (red & 0xFF) << 16 | (green & 0xFF) << 8 | blue & 0xFF);
		}

		@Override
		public VertexConsumer setColor(int color) {
			ints.set(ints.size() - 3, color);
			return this;
		}

		@Override
		public VertexConsumer setUv(float u, float v) {
			floats.set(floats.size() - 5, u);
			floats.set(floats.size() - 4, v);
			return this;
		}

		@Override
		public VertexConsumer setUv1(int u, int v) {
			ints.set(ints.size() - 2, u & 0xFFFF | v << 16);
			return this;
		}

		@Override
		public VertexConsumer setUv2(int u, int v) {
			ints.set(ints.size() - 1, u & 0xFFFF | v << 16);
			return this;
		}

		@Override
		public VertexConsumer setUv3(float u, float v) {
			return this;
		}

		@Override
		public VertexConsumer setNormal(float x, float y, float z) {
			floats.set(floats.size() - 3, x);
			floats.set(floats.size() - 2, y);
			floats.set(floats.size() - 1, z);
			return this;
		}

		@Override
		public VertexConsumer setLineWidth(float lineWidth) {
			return this;
		}
	}
}
*///? }
