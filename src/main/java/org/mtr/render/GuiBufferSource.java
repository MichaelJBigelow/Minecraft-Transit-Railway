package org.mtr.render;

//? if >= 26.4 {
/*import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.renderpearl.api.textures.AddressMode;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuSampler;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import gg.essential.elementa.renderer.ElementaExtractor;
import gg.essential.universal.UGraphics;
import gg.essential.universal.UMatrixStack;
import gg.essential.universal.render.UGpuSampler;
import gg.essential.universal.render.UGpuTextureView;
import gg.essential.universal.render.URenderPipeline;
import gg.essential.universal.shader.BlendState;
import gg.essential.universal.vertex.UVertexConsumer;
import kotlin.Pair;
import kotlin.Unit;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.client.gui.font.TextRenderable;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.rendertype.PreparedRenderType;
import net.minecraft.util.FormattedCharSequence;
import org.jspecify.annotations.Nullable;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.Object2ObjectOpenHashMap;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.ObjectArrayList;

import java.util.List;
import java.util.function.Consumer;

// The buffer source for Elementa menus. From 26.4 a component no longer draws: it describes itself to
// an extractor, and everything described is sorted, batched and drawn at the end. This turns what the
// mod's components write into such descriptions, so that they can carry on drawing the way they do on
// every other version, including through the code they share with the world, such as railway signs.
//
// It works like the buffer source the game used to have. Quads for the same layer are gathered into one
// batch, which is handed over when another layer is asked for or when endBatch is called. As before,
// anything written has to be followed by endBatch before something else may be drawn over it.
//
// Components are laid out in the scaled units of the interface, whereas the extractor works in the
// pixels of the screen. That is converted when a batch is handed over. Render thread only.
public final class GuiBufferSource extends SubmitBufferSource {

	private final ElementaExtractor extractor;
	@Nullable
	private Batch batch;
	// When set, batches are gathered here rather than handed to the extractor.
	@Nullable
	private ObjectArrayList<Batch> capturedBatches;

	// Two wrappers around one texture do not count as the same texture, which would keep quads apart that
	// can be drawn together, so each is only wrapped once per menu.
	private static final Object2ObjectOpenHashMap<GpuTextureView, UGpuTextureView> TEXTURE_VIEWS = new Object2ObjectOpenHashMap<>();

	public static final UGpuSampler NEAREST_SAMPLER = UGpuSampler.Companion.get(UGpuSampler.AddressMode.CLAMP_TO_EDGE, UGpuSampler.AddressMode.CLAMP_TO_EDGE, UGpuSampler.FilterMode.NEAREST, UGpuSampler.FilterMode.NEAREST, false);

	private static final URenderPipeline COLOR_PIPELINE = build(URenderPipeline.Companion.builderWithDefaultShader("mtr:gui_color", UGraphics.DrawMode.QUADS, UGraphics.CommonVertexFormats.POSITION_COLOR));
	private static final URenderPipeline TEXTURE_PIPELINE = build(URenderPipeline.Companion.builderWithDefaultShader("mtr:gui_texture", UGraphics.DrawMode.QUADS, UGraphics.CommonVertexFormats.POSITION_TEXTURE_COLOR));
	// Glyphs of scalable fonts are stored in textures with a single channel, which holds how much of
	// each pixel is covered.
	private static final URenderPipeline GRAYSCALE_TEXTURE_PIPELINE = build(URenderPipeline.Companion.builderWithLegacyShader("mtr:gui_grayscale_texture", UGraphics.DrawMode.QUADS, UGraphics.CommonVertexFormats.POSITION_TEXTURE_COLOR, """
		varying vec2 textureCoordinates;
		void main() {
			textureCoordinates = gl_MultiTexCoord0.st;
			gl_Position = gl_ModelViewProjectionMatrix * gl_Vertex;
			gl_FrontColor = gl_Color;
		}
		""".replace("\t", ""), """
		uniform sampler2D Sampler0;
		varying vec2 textureCoordinates;
		void main() {
			gl_FragColor = texture2D(Sampler0, textureCoordinates).rrrr * gl_Color;
		}
		""".replace("\t", "")));

	private GuiBufferSource(ElementaExtractor extractor) {
		super(null, null);
		this.extractor = extractor;
	}

	// Called by a component that is about to draw. Returns the matrix to draw with, which starts out
	// empty because a component knows its own position.
	public static UMatrixStack begin(ElementaExtractor extractor) {
		setCurrent(new GuiBufferSource(extractor));
		return new UMatrixStack();
	}

	// Called once the whole menu has been drawn.
	public static void end() {
		setCurrent(null);
		TEXTURE_VIEWS.clear();
	}

	// Draws quads straight away, as a batch of their own. Without a texture they are plain colours.
	public static void draw(@Nullable UGpuTextureView textureView, UGpuSampler sampler, Consumer<UVertexConsumer> consumer) {
		final GuiBufferSource guiBufferSource = getCurrentForMenu();
		guiBufferSource.endBatch();
		consumer.accept(UVertexConsumer.of(guiBufferSource.getBuffer(textureView == null ? COLOR_PIPELINE : TEXTURE_PIPELINE, textureView, sampler)));
		guiBufferSource.endBatch();
	}

	// Returns what is drawn during the callback instead of making it a part of the menu.
	static ObjectArrayList<Batch> capture(Runnable callback) {
		final GuiBufferSource guiBufferSource = getCurrentForMenu();
		guiBufferSource.endBatch();
		final ObjectArrayList<Batch> batches = new ObjectArrayList<>();
		guiBufferSource.capturedBatches = batches;
		try {
			callback.run();
			guiBufferSource.endBatch();
		} finally {
			guiBufferSource.capturedBatches = null;
		}
		return batches;
	}

	@Override
	public VertexConsumer getBuffer(RenderType renderLayer) {
		if (renderLayer == MoreRenderLayers.getSignBackground()) {
			return getBuffer(COLOR_PIPELINE, (UGpuTextureView) null, NEAREST_SAMPLER);
		}

		// Any layer can be used, but only its texture matters here
		for (final PreparedRenderType.Texture texture : renderLayer.prepare().textures()) {
			if (texture.name().equals("Sampler0")) {
				return getBuffer(TEXTURE_PIPELINE, texture.textureView(), convert(texture.sampler()));
			}
		}

		return getBuffer(COLOR_PIPELINE, (UGpuTextureView) null, NEAREST_SAMPLER);
	}

	@Override
	public void submit(int order, RenderType renderLayer, Consumer<VertexConsumer> callback) {
		callback.accept(getBuffer(renderLayer));
	}

	@Override
	public void submitText(PoseStack matrixStack, FormattedCharSequence text, float x, float y, int color, boolean shadow, int light) {
		Minecraft.getInstance().font.prepareText(text, x, y, color, shadow, false, 0).visit(new Font.GlyphVisitor() {
			@Override
			public void acceptRenderable(TextRenderable renderable) {
				final URenderPipeline pipeline = renderable.guiPipeline() == GuiPipeline.TEXT_GRAYSCALE ? GRAYSCALE_TEXTURE_PIPELINE : TEXTURE_PIPELINE;
				renderable.render(matrixStack.last().pose(), getBuffer(pipeline, renderable.textureView(), NEAREST_SAMPLER), light, true);
			}
		});
	}

	@Override
	public void endBatch() {
		if (batch != null) {
			if (batch.getVertexCount() > 0) {
				if (capturedBatches == null) {
					batch.extract(extractor);
				} else {
					capturedBatches.add(batch);
				}
			}
			batch = null;
		}
	}

	private VertexConsumer getBuffer(URenderPipeline pipeline, @Nullable GpuTextureView textureView, UGpuSampler sampler) {
		return getBuffer(pipeline, textureView == null ? null : TEXTURE_VIEWS.computeIfAbsent(textureView, key -> UGraphics.getPlatformAdapter().textureView(textureView)), sampler);
	}

	private VertexConsumer getBuffer(URenderPipeline pipeline, @Nullable UGpuTextureView textureView, UGpuSampler sampler) {
		if (batch == null || !batch.matches(pipeline, textureView, sampler)) {
			endBatch();
			batch = new Batch(pipeline, textureView, sampler);
		}
		return batch.vertices;
	}

	private static GuiBufferSource getCurrentForMenu() {
		if (getCurrent() instanceof GuiBufferSource guiBufferSource) {
			return guiBufferSource;
		} else {
			throw new IllegalStateException("No menu is being drawn right now");
		}
	}

	private static UGpuSampler convert(GpuSampler sampler) {
		return UGpuSampler.Companion.get(
			sampler.getAddressModeU() == AddressMode.REPEAT ? UGpuSampler.AddressMode.REPEAT : UGpuSampler.AddressMode.CLAMP_TO_EDGE,
			sampler.getAddressModeV() == AddressMode.REPEAT ? UGpuSampler.AddressMode.REPEAT : UGpuSampler.AddressMode.CLAMP_TO_EDGE,
			sampler.getMinFilter() == FilterMode.LINEAR ? UGpuSampler.FilterMode.LINEAR : UGpuSampler.FilterMode.NEAREST,
			sampler.getMagFilter() == FilterMode.LINEAR ? UGpuSampler.FilterMode.LINEAR : UGpuSampler.FilterMode.NEAREST,
			false
		);
	}

	// There is no depth buffer to test against. What was drawn last is on top.
	private static URenderPipeline build(URenderPipeline.Builder builder) {
		builder.setBlendState(BlendState.ALPHA);
		return builder.build();
	}

	// Quads that share a texture. The texture is looked up while the menu is being described, because
	// that may load it, which is no longer possible by the time the vertices are asked for.
	record Batch(URenderPipeline pipeline, @Nullable UGpuTextureView textureView, UGpuSampler sampler, RecordingVertexConsumer vertices) {

		private Batch(URenderPipeline pipeline, @Nullable UGpuTextureView textureView, UGpuSampler sampler) {
			this(pipeline, textureView, sampler, new RecordingVertexConsumer());
		}

		private boolean matches(URenderPipeline pipeline, @Nullable UGpuTextureView textureView, UGpuSampler sampler) {
			return this.pipeline == pipeline && this.sampler.equals(sampler) && (textureView == null ? this.textureView == null : textureView.equals(this.textureView));
		}

		int getVertexCount() {
			return vertices.ints.size() / RecordingVertexConsumer.INTS_PER_VERTEX;
		}

		void write(UVertexConsumer vertexConsumer, float scale) {
			for (int i = 0; i < getVertexCount(); i++) {
				final int j = i * RecordingVertexConsumer.FLOATS_PER_VERTEX;
				final int color = vertices.ints.getInt(i * RecordingVertexConsumer.INTS_PER_VERTEX);
				vertexConsumer.pos(UMatrixStack.UNIT, vertices.floats.getFloat(j) * scale, vertices.floats.getFloat(j + 1) * scale, vertices.floats.getFloat(j + 2) * scale);
				if (textureView != null) {
					vertexConsumer.tex(vertices.floats.getFloat(j + 3), vertices.floats.getFloat(j + 4));
				}
				vertexConsumer.color(color >> 16 & 0xFF, color >> 8 & 0xFF, color & 0xFF, color >>> 24).endVertex();
			}
		}

		private void extract(ElementaExtractor extractor) {
			final float scale = extractor.getGuiScale();
			float minX = Float.MAX_VALUE;
			float minY = Float.MAX_VALUE;
			float maxX = -Float.MAX_VALUE;
			float maxY = -Float.MAX_VALUE;
			for (int i = 0; i < vertices.floats.size(); i += RecordingVertexConsumer.FLOATS_PER_VERTEX) {
				final float x = vertices.floats.getFloat(i) * scale;
				final float y = vertices.floats.getFloat(i + 1) * scale;
				minX = Math.min(minX, x);
				minY = Math.min(minY, y);
				maxX = Math.max(maxX, x);
				maxY = Math.max(maxY, y);
				// Everything lies on one plane, so depth would only risk being clipped
				vertices.floats.set(i + 2, 0);
			}

			extractor.custom(
				(int) Math.floor(minX), (int) Math.floor(minY), (int) Math.ceil(maxX), (int) Math.ceil(maxY),
				pipeline,
				textureView == null ? List.of() : List.of(new Pair<>(textureView, sampler)),
				getVertexCount(),
				(vertexConsumer, offsetX, offsetY) -> {
					write(vertexConsumer, scale);
					return Unit.INSTANCE;
				}
			);
		}
	}
}
*///? }
