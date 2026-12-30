package org.mtr.model;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.*;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;
import org.joml.Matrix4f;
import org.jspecify.annotations.Nullable;
import org.mtr.resource.RenderStage;

import java.util.function.Consumer;

import org.mtr.libraries.it.unimi.dsi.fastutil.objects.Object2ObjectOpenHashMap;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.api.commands.RenderPass;
import net.minecraft.client.renderer.DynamicGpuData;
import net.minecraft.client.renderer.rendertype.RenderType;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import net.minecraft.client.renderer.oit.OitStage;
import net.minecraft.client.renderer.rendertype.PreparedRenderType;
import org.mtr.render.MoreRenderLayers;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.ObjectArrayList;
import org.joml.Vector3f;
import org.joml.Vector4f;

/**
 * One drawable mesh — a single texture, a single GPU vertex buffer, one draw call.
 *
 * <p>Instances are created during model build (see
 * {@link NewOptimizedModelGroup#build(com.mojang.renderpearl.api.pipeline.PrimitiveTopology)}) and live for the rest of
 * the parent loader's lifetime. The buffer is uploaded once via
 * {@link VertexBuffer#uploadStatic}; subsequent frames just call {@link #render} and
 * the GPU re-uses the stored vertices.</p>
 *
 * <p>If the supplied {@code callback} is {@code null}, no buffer is allocated and both
 * {@link #begin} and {@link #render} no-op. This is the path for empty groups.</p>
 *
 * <p><b>Naming note:</b> the "New" prefix is historical — there is no non-{@code New}
 * counterpart any more. See {@code docs/MIGRATIONS.md} §4 for the planned rename.</p>
 */
public final class NewOptimizedModel {

	public final Identifier texture;
	// One mesh per vertex layout the render layer has been seen to read. The layout is not fixed:
	// with a shader pack active, Iris reports an extended entity layout during level rendering and
	// extends any buffer built then, and the pack can be switched on or off while the model is in
	// use. A mesh packed for one layout and drawn through the other is walked at the wrong stride,
	// which is what tore every train apart the moment shaders were enabled mid-session. So the
	// callback is kept, the mesh for the layout in force is looked up before each batch, and a
	// missing one is built then. The lists the callback closes over are held by the model loader
	// for its lifetime anyway, so keeping it costs little.
	@Nullable
	private final Consumer<VertexConsumer> callback;
	private final Object2ObjectOpenHashMap<VertexFormat, Mesh> meshes = new Object2ObjectOpenHashMap<>();
	@Nullable
	private Mesh mesh;

	private record Mesh(GpuBuffer vertexBuffer, int indexCount) {
	}
	private final com.mojang.renderpearl.api.pipeline.PrimitiveTopology drawMode;

	/**
	 * Reusable model-view matrix scratch — render is single-threaded on the GL thread, so
	 * a single buffer avoids a per-draw allocation. See {@code docs/PERFORMANCE.md} §3.2.
	 */
	private static final Matrix4f MODEL_VIEW_SCRATCH = new Matrix4f();
	private static final Vector3f MODEL_OFFSET_SCRATCH = new Vector3f();
	private static final Matrix4f TEXTURE_MATRIX_SCRATCH = new Matrix4f();

	// Every instance's uniform values have to exist at once, because they are written in one batch
	// before the pass opens, so a single scratch matrix is not enough.
	// These pools grow to the largest batch seen and are then reused, so nothing is allocated per instance once the frames settle. Both
	// are only read again by writeTransforms, which happens before the next batch touches them.
	private static final ObjectArrayList<Matrix4f> MODEL_VIEW_POOL = new ObjectArrayList<>();
	private static final ObjectArrayList<Vector4f> COLOR_MODULATOR_POOL = new ObjectArrayList<>();
	/**
	 * Pre-built {@code colorModulator} arrays for every value of {@code lightMultiplier}
	 * the renderer ever emits. The renderer derives {@code lightMultiplier} from a 4-bit
	 * lightmap value (16 levels), or sets {@code 1.0f} for full-bright stages. We pack
	 * that into a 17-entry table — index {@code 0..15} for {@code i / 15f}, index
	 * {@code 16} for the full-bright case. Callers that supply a different value (e.g.
	 * fractional dimming for cinematic fades) fall back to a freshly allocated array.
	 * See {@code docs/PERFORMANCE.md} §3.2 item 1.
	 */
	private static final float[][] COLOR_MODULATORS;

	static {
		COLOR_MODULATORS = new float[17][];
		for (int i = 0; i < 16; i++) {
			final float v = i / 15f;
			COLOR_MODULATORS[i] = new float[]{v, v, v, 1f};
		}
		COLOR_MODULATORS[16] = new float[]{1f, 1f, 1f, 1f};
	}

	/**
	 * @param texture     the texture this mesh draws with
	 * @param drawMode    the GL primitive type ({@code TRIANGLES} for OBJ, {@code QUADS} for
	 *                    Blockbench)
	 * @param renderStage the stage this mesh is drawn in, which decides the render layer
	 * @param callback    the vertex-emitter callback invoked exactly once to populate the
	 *                    buffer, or {@code null} to skip buffer creation entirely
	 */
	public NewOptimizedModel(Identifier texture, com.mojang.renderpearl.api.pipeline.PrimitiveTopology drawMode, RenderStage renderStage, @Nullable Consumer<VertexConsumer> callback) {
		this.texture = texture;
		this.drawMode = drawMode;
		this.callback = callback;
		// Built now for the layout the layer reports at this moment, so that the usual case pays
		// nothing at draw time; a layout first seen while drawing is built then, in prepare.
		if (callback != null) {
			final VertexFormat format = MoreRenderLayers.get(renderStage, texture).format();
			meshes.put(format, build(format));
		}
	}

	// Packs the mesh for one layout and hands it to the GPU. From 26.1 the vertex data lives in a
	// GpuBuffer rather than a VertexBuffer, and the index count has to be kept because the draw
	// call needs it; the old VertexBuffer carried that itself.
	//
	// Packed in the format of the layer that will draw it, rather than one fixed format. Up to
	// 26.1 the buffer carried its own format and set the attribute pointers from it, so a mesh
	// whose layout was merely a superset of what the shader read still drew correctly. From
	// 26.1 the layout comes from the pipeline instead: the light stages draw through the beacon
	// beam pipeline, which reads a 32 byte vertex, so a 36 byte entity vertex was walked at the
	// wrong stride and every position after the first was read out of the middle of the
	// previous vertex. The result was the lit parts of a model streaming off to infinity while
	// everything drawn through an entity layer looked right.
	//
	// Built through an allocator of its own rather than the shared tesselator. Beginning on the
	// shared one hands out a builder over a single buffer, so a mesh built while another is part
	// way through overwrites it, and the result is a model with some of its corners belonging to
	// something else. The versions before this one avoided it too, by way of uploadStatic, which
	// allocates privately for the same reason. The upload happens while the allocator is still
	// open, because the mesh points into memory the allocator owns until then.
	@Nullable
	private Mesh build(VertexFormat format) {
		try (final ByteBufferBuilder byteBufferBuilder = new ByteBufferBuilder(1536)) {
			final BufferBuilder bufferBuilder = new BufferBuilder(byteBufferBuilder, drawMode, format);
			callback.accept(bufferBuilder);
			try (final MeshData meshData = bufferBuilder.build()) {
				if (meshData == null) {
					return null;
				}
				return new Mesh(RenderSystem.getDevice().createBuffer(() -> "MTR model " + texture, GpuBuffer.USAGE_VERTEX, meshData.vertexBuffer()), meshData.drawState().indexCount());
			}
		}
	}

	// Selects the mesh for the layout the layer reads now, building it if this is the first time
	// that layout has been seen. Called before the render pass is opened, because building
	// uploads, and an upload cannot be issued while a pass is open.
	public void prepare(RenderType renderLayer) {
		if (callback == null) {
			mesh = null;
			return;
		}
		final VertexFormat format = renderLayer.format();
		if (!meshes.containsKey(format)) {
			meshes.put(format, build(format));
		}
		mesh = meshes.get(format);
	}

	/**
	 * Issue the draw call after {@link #begin(CompiledShaderProgram)} has bound the buffer.
	 *
	 * @param matrix4f        the per-instance model matrix multiplied into the active view matrix
	 * @param lightMultiplier brightness scale in {@code [0, 1]}; {@code 1} for full-bright stages
	 * @param shaderProgram   the active shader, may be {@code null} during reload
	 */
	public static DynamicGpuData.Transform transformFor(int index, Matrix4f matrix4f, float lightMultiplier) {
		while (MODEL_VIEW_POOL.size() <= index) {
			MODEL_VIEW_POOL.add(new Matrix4f());
			COLOR_MODULATOR_POOL.add(new Vector4f());
		}
		final float[] colorModulator = colorModulatorFor(lightMultiplier);
		return new DynamicGpuData.Transform(
			MODEL_VIEW_POOL.get(index).set(RenderSystem.getModelViewStack()).mul(matrix4f),
			COLOR_MODULATOR_POOL.get(index).set(colorModulator[0], colorModulator[1], colorModulator[2], colorModulator[3]),
			MODEL_OFFSET_SCRATCH,
			TEXTURE_MATRIX_SCRATCH
		);
	}

	// Everything needed to draw a batch of this model once a pass is open. Loading textures, writing
	// uniforms and growing the shared index buffer are all impossible by then, so they happen here.
	@Nullable
	public Draw createDraw(RenderType renderLayer, DynamicGpuData.Transform[] transforms) {
		prepare(renderLayer);
		if (mesh == null) {
			return null;
		}
		RenderSystem.getSequentialBuffer(drawMode).requestIndexCount(mesh.indexCount());
		return new Draw(mesh, drawMode, renderLayer.prepare(), RenderSystem.getDynamicUniforms().writeTransforms(transforms));
	}

	public record Draw(Mesh mesh, com.mojang.renderpearl.api.pipeline.PrimitiveTopology drawMode, PreparedRenderType preparedRenderType, GpuBufferSlice[] transforms) {

		// The stage is only given while the game is working out order independent transparency, which
		// draws everything translucent once for each stage through a different pipeline.
		public void draw(RenderPass renderPass, @Nullable OitStage oitStage) {
			final RenderPipeline renderPipeline = preparedRenderType.pipelineProvider().apply(oitStage);
			if (renderPipeline == null) {
				return;
			}

			renderPass.setPipeline(RenderSystem.getCompiledPipeline(renderPipeline, renderPass.activeSubpass()));
			RenderSystem.bindDefaultUniforms(renderPass);
			renderPass.setVertexBuffer(0, mesh.vertexBuffer().slice());
			preparedRenderType.textures().forEach(texture -> renderPass.setUniform(texture.name(), texture.textureView(), texture.sampler()));

			final RenderSystem.AutoStorageIndexBuffer autoStorageIndexBuffer = RenderSystem.getSequentialBuffer(drawMode);
			renderPass.setIndexBuffer(autoStorageIndexBuffer.getBuffer(), autoStorageIndexBuffer.type());

			for (final GpuBufferSlice transform : transforms) {
				renderPass.setUniform("DynamicTransforms", transform);
				renderPass.drawIndexed(mesh.indexCount(), 1, 0, 0, 0);
			}
		}
	}

	// Unused from 26.1: meshes are uploaded straight into a GpuBuffer by their owner.

	private static float[] colorModulatorFor(float lightMultiplier) {
		// Map [0, 1] → 16-step quantised table when possible; otherwise allocate.
		if (lightMultiplier >= 1f) {
			return COLOR_MODULATORS[16];
		}
		if (lightMultiplier <= 0f) {
			return COLOR_MODULATORS[0];
		}
		final int index = Math.round(lightMultiplier * 15f);
		final float quantised = index / 15f;
		// Only return the cached array when the requested value rounds cleanly — otherwise
		// allocate to preserve exact appearance for callers passing arbitrary floats.
		//noinspection FloatingPointEquality
		if (quantised == lightMultiplier) {
			return COLOR_MODULATORS[index];
		}
		return new float[]{lightMultiplier, lightMultiplier, lightMultiplier, 1f};
	}

	/**
	 * Bind this model's vertex buffer and initialise the shader uniforms for the current
	 * GL state. Must be paired with one or more {@link #render(Matrix4f, float, CompiledShaderProgram)}
	 * calls per frame, then the next mesh's {@code begin(...)}.
	 */
	// Unused from 26.4: a batch is drawn in one go by the record above.
}
