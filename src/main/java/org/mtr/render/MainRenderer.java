package org.mtr.render;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import lombok.Getter;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
//? if >= 26.1 {
/*import com.mojang.blaze3d.systems.RenderPass;
import net.minecraft.client.renderer.DynamicUniforms;
import net.minecraft.client.renderer.rendertype.RenderTypes;
//? if >= 26.4 {
import net.minecraft.client.renderer.SubmitNodeStorage;
import net.minecraft.client.renderer.oit.OitStage;
import net.minecraft.client.renderer.state.level.CameraRenderState;
//? } else {
import com.mojang.blaze3d.buffers.GpuBufferSlice;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.textures.GpuTextureView;
import net.minecraft.client.renderer.texture.AbstractTexture;
import java.util.OptionalDouble;
import java.util.OptionalInt;
//? }
*///? }
import org.jspecify.annotations.Nullable;
import org.mtr.MTRClient;
import org.mtr.client.DynamicTextureCache;
import org.mtr.client.MinecraftClientData;
import org.mtr.client.VehicleRidingMovement;
import org.mtr.core.data.InterchangeColorsForStationName;
import org.mtr.data.ArrivalsCacheClient;
import org.mtr.data.IGui;
import org.mtr.generated.lang.TranslationProvider;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.Object2ObjectArrayMap;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.Object2ObjectOpenHashMap;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.ObjectArrayList;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.ObjectIntImmutablePair;
import org.mtr.model.NewOptimizedModel;
import org.mtr.registry.KeyBindings;
import org.mtr.resource.RenderStage;

import java.awt.*;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

/**
 * Top-level coordinator for every per-frame rendering operation the mod performs.
 *
 * <p>Three responsibilities live here:</p>
 * <ol>
 *   <li><b>Tick management</b> — {@link #render(PoseStack, MultiBufferSource, Vec3)}
 *       is the single entry point the loader (Fabric / NeoForge) wires into the world-render
 *       pipeline. It advances {@link #timerMillis}, ticks {@link DynamicTextureCache},
 *       riding state, and the arrivals cache, then dispatches into the per-domain
 *       renderers ({@link RenderVehicles}, {@link RenderLifts}, {@link RenderRails}).</li>
 *   <li><b>Batched draw scheduling</b> — code anywhere in the mod can call
 *       {@link #scheduleRender(ResourceLocation, boolean, QueuedRenderLayer, ScheduledRender)} or
 *       {@link #renderModel(Object2ObjectOpenHashMap, StoredMatrixTransformations, int)} to
 *       enqueue draw work for the current frame. The drains at the end of
 *       {@link #render(PoseStack, MultiBufferSource, Vec3)} sort and dispatch by
 *       {@link QueuedRenderLayer} and {@link RenderStage}.</li>
 *   <li><b>Shared frame utilities</b> — {@link #getFlashingLight()},
 *       {@link #getFlashingColor(Color, int)}, and {@link #getInterchangeRouteNames(Consumer)}
 *       hand out values derived from the current frame timer / world state, so renderers
 *       don't reinvent them.</li>
 * </ol>
 *
 * <p>The class also exposes the shared {@link #WORKER_THREAD} used for off-main-thread work
 * (occlusion culling, dynamic-texture generation, model parsing). See
 * {@link WorkerThread} for the queueing contract.</p>
 *
 * <p><b>Threading:</b> every method on this class except {@code WORKER_THREAD}'s public
 * surface must be called on the render thread. The internal {@code RENDERS} /
 * {@code CURRENT_RENDERS} / {@code MODEL_RENDERS*} maps are not thread-safe.</p>
 *
 * @see WorkerThread
 * @see QueuedRenderLayer
 * @see NewOptimizedModel
 */
public class MainRenderer {

	/**
	 * Get a continuously ticking timer for rendering, suitable for animations.
	 * Returns a value in milliseconds representing the time elapsed, incremented when
	 * {@link MainRenderer#render(PoseStack, MultiBufferSource, Vec3)} is invoked.
	 */
	@Getter
	private static long timerMillis;
	private static long lastRenderedMillis;

	/**
	 * Shared off-main-thread worker for occlusion culling and dynamic texture generation.
	 * Submit work via {@link WorkerThread#scheduleVehicles(Consumer)} and friends, or by
	 * posting directly to {@link WorkerThread#worker} for one-shot tasks like model parsing.
	 */
	public static final WorkerThread WORKER_THREAD = new WorkerThread();

	private static final int FLASHING_INTERVAL = 1000;
	private static final int TOTAL_RENDER_STAGES = 2;
	/**
	 * Cached enum-values arrays. The render loop walks these many times per frame so we hold a single
	 * shared snapshot. See {@code docs/PERFORMANCE.md} §3.3.
	 */
	private static final QueuedRenderLayer[] QUEUED_RENDER_LAYERS = QueuedRenderLayer.values();
	/**
	 * Reusable identifier for {@link #scheduleRender(QueuedRenderLayer, ScheduledRender)} — see {@code docs/PERFORMANCE.md} §4.3.
	 */
	private static final ResourceLocation EMPTY_IDENTIFIER = ResourceLocation.parse("");
	private static final ObjectArrayList<ObjectArrayList<Object2ObjectArrayMap<ResourceLocation, ObjectArrayList<ScheduledRender>>>> RENDERS = new ObjectArrayList<>(TOTAL_RENDER_STAGES);
	private static final ObjectArrayList<ObjectArrayList<Object2ObjectArrayMap<ResourceLocation, ObjectArrayList<ScheduledRender>>>> CURRENT_RENDERS = new ObjectArrayList<>(TOTAL_RENDER_STAGES);
	private static final ObjectArrayList<ScheduledTextRender> TEXT_RENDERS = new ObjectArrayList<>(TOTAL_RENDER_STAGES);
	private static final ObjectArrayList<ScheduledTextRender> CURRENT_TEXT_RENDERS = new ObjectArrayList<>(TOTAL_RENDER_STAGES);
	private static final Object2ObjectOpenHashMap<NewOptimizedModel, Object2ObjectOpenHashMap<RenderStage, ObjectArrayList<ObjectIntImmutablePair<StoredMatrixTransformations>>>> MODEL_RENDERS = new Object2ObjectOpenHashMap<>();
	private static final Object2ObjectOpenHashMap<NewOptimizedModel, Object2ObjectOpenHashMap<RenderStage, ObjectArrayList<ObjectIntImmutablePair<StoredMatrixTransformations>>>> MODEL_RENDERS_TRANSLUCENT = new Object2ObjectOpenHashMap<>();
//? if >= 26.4 {
	/*private static final ObjectArrayList<NewOptimizedModel.Draw> MODEL_DRAWS = new ObjectArrayList<>();
	private static final ObjectArrayList<NewOptimizedModel.Draw> MODEL_DRAWS_TRANSLUCENT = new ObjectArrayList<>();
	// What this frame is made of, kept so that it can be drawn again into the shadow map of a shader
	// pack. The queued renders and entities are kept in the lists above.
	private static final Object2ObjectOpenHashMap<NewOptimizedModel, Object2ObjectOpenHashMap<RenderStage, ObjectArrayList<ObjectIntImmutablePair<StoredMatrixTransformations>>>> CURRENT_MODEL_RENDERS = new Object2ObjectOpenHashMap<>();
	private static final Object2ObjectOpenHashMap<NewOptimizedModel, Object2ObjectOpenHashMap<RenderStage, ObjectArrayList<ObjectIntImmutablePair<StoredMatrixTransformations>>>> CURRENT_MODEL_RENDERS_TRANSLUCENT = new Object2ObjectOpenHashMap<>();
	private static final ObjectArrayList<ScheduledTextRender> ENTITY_RENDERS = new ObjectArrayList<>();
	private static final ObjectArrayList<ScheduledTextRender> CURRENT_ENTITY_RENDERS = new ObjectArrayList<>();
	private static Vec3 currentOffset = Vec3.ZERO;
	@Nullable
	private static CameraRenderState currentCameraRenderState;
*///? }

	static {
		for (int i = 0; i < TOTAL_RENDER_STAGES; i++) {
			final int renderStageCount = QUEUED_RENDER_LAYERS.length;
			final ObjectArrayList<Object2ObjectArrayMap<ResourceLocation, ObjectArrayList<ScheduledRender>>> rendersList = new ObjectArrayList<>(renderStageCount);
			final ObjectArrayList<Object2ObjectArrayMap<ResourceLocation, ObjectArrayList<ScheduledRender>>> currentRendersList = new ObjectArrayList<>(renderStageCount);

			for (int j = 0; j < renderStageCount; j++) {
				rendersList.add(j, new Object2ObjectArrayMap<>());
				currentRendersList.add(j, new Object2ObjectArrayMap<>());
			}

			RENDERS.add(i, rendersList);
			CURRENT_RENDERS.add(i, currentRendersList);
		}
	}

	/**
	 * Per-frame entry point invoked by the loader's world-render hook.
	 *
	 * <p>Advances {@link #timerMillis} by the elapsed wall-clock time, ticks the simulation
	 * mirror (vehicles, lifts, riding state, arrivals cache, dynamic texture cache), then
	 * dispatches into {@link RenderVehicles}, {@link RenderLifts} and {@link RenderRails}.
	 * Finally drains the {@code MODEL_RENDERS*} maps and the scheduled-render queues into
	 * actual draw calls grouped by render layer.</p>
	 *
	 * @param matrixStack            the current world matrix stack (caller-owned, do not retain)
	 * @param vertexConsumerProvider the buffer source for this frame
	 * @param offset                 the camera-relative offset for the world frame
	 */
	public static void render(PoseStack matrixStack, MultiBufferSource vertexConsumerProvider, Vec3 offset) {
//? if >= 26.4 {
		/*// Cleared before anything can return early, as what is in here only lasts for one frame.
		MODEL_DRAWS.clear();
		MODEL_DRAWS_TRANSLUCENT.clear();
		CURRENT_MODEL_RENDERS.clear();
		CURRENT_MODEL_RENDERS_TRANSLUCENT.clear();
		CURRENT_ENTITY_RENDERS.clear();
		IrisShadows.initialize();

*///? }
		final Minecraft minecraftClient = Minecraft.getInstance();
		final ClientLevel clientWorld = minecraftClient.level;
		final LocalPlayer clientPlayerEntity = minecraftClient.player;

		if (clientWorld == null || clientPlayerEntity == null) {
			return;
		}

		final long millisElapsed = getMillisElapsed();
		timerMillis += millisElapsed;

		MinecraftClientData.getInstance().blockedRailIds.clear();
		MinecraftClientData.getInstance().vehicles.forEach(vehicle -> vehicle.simulate(millisElapsed));
		MinecraftClientData.getInstance().lifts.forEach(lift -> {
			lift.tick(millisElapsed);
			if (VehicleRidingMovement.isRiding(lift.getId()) && VehicleRidingMovement.showShiftProgressBar()) {
//? if >= 26.1 {
/*				clientPlayerEntity.sendOverlayMessage(TranslationProvider.GUI_MTR_PRESS_TO_SELECT_FLOOR.getText(KeyBindings.LIFT_MENU.getTranslatedKeyMessage().getString()));
*///? } else {
				clientPlayerEntity.displayClientMessage(TranslationProvider.GUI_MTR_PRESS_TO_SELECT_FLOOR.getText(KeyBindings.LIFT_MENU.getTranslatedKeyMessage().getString()), true);
//? }
			}
		});
		lastRenderedMillis = MTRClient.getGameMillis();
		WORKER_THREAD.start();
		DynamicTextureCache.instance.tick();
		// Tick the riding cool down (dismount player if they are no longer riding a vehicle) and store the player offset cache
		VehicleRidingMovement.tick();
		ArrivalsCacheClient.INSTANCE.tick();

		final Vec3 cameraShakeOffset = clientPlayerEntity.position().subtract(offset);
		RenderVehicles.render(millisElapsed, cameraShakeOffset);
		RenderLifts.render(millisElapsed, cameraShakeOffset);
		RenderRails.render(matrixStack, vertexConsumerProvider, offset);
		RenderPassengers.render();

//? if >= 26.4 {
		/*gatherModelDraws(matrixStack, MODEL_RENDERS, offset, MODEL_DRAWS, MODEL_DRAWS_TRANSLUCENT);
		gatherModelDraws(matrixStack, MODEL_RENDERS_TRANSLUCENT, offset, MODEL_DRAWS, MODEL_DRAWS_TRANSLUCENT);
		CURRENT_MODEL_RENDERS.putAll(MODEL_RENDERS);
		CURRENT_MODEL_RENDERS_TRANSLUCENT.putAll(MODEL_RENDERS_TRANSLUCENT);
		CURRENT_ENTITY_RENDERS.addAll(ENTITY_RENDERS);
		ENTITY_RENDERS.clear();
		currentOffset = offset;
		currentCameraRenderState = vertexConsumerProvider.cameraRenderState;
*///? } else {
		renderModel(matrixStack, MODEL_RENDERS, offset);
		renderModel(matrixStack, MODEL_RENDERS_TRANSLUCENT, offset);
//? }
		MODEL_RENDERS.clear();
		MODEL_RENDERS_TRANSLUCENT.clear();

		for (int i = 0; i < TOTAL_RENDER_STAGES; i++) {
			for (int j = 0; j < QUEUED_RENDER_LAYERS.length; j++) {
				CURRENT_RENDERS.get(i).get(j).clear();
				CURRENT_RENDERS.get(i).get(j).putAll(RENDERS.get(i).get(j));
				RENDERS.get(i).get(j).clear();
			}
		}

		CURRENT_TEXT_RENDERS.clear();
		CURRENT_TEXT_RENDERS.addAll(TEXT_RENDERS);
		TEXT_RENDERS.clear();

		for (int i = 0; i < TOTAL_RENDER_STAGES; i++) {
			final int priority = i;
			for (int j = 0; j < QUEUED_RENDER_LAYERS.length; j++) {
				final QueuedRenderLayer queuedRenderLayer = QUEUED_RENDER_LAYERS[j];
				CURRENT_RENDERS.get(i).get(j).forEach((key, value) -> {
					final RenderType renderLayer = getRenderLayer(queuedRenderLayer, key);
//? if >= 26.4 {
					/*vertexConsumerProvider.submit(priority, renderLayer, vertexConsumer -> value.forEach(renderer -> renderer.accept(matrixStack, vertexConsumer, offset)));
*///? } else {
					value.forEach(renderer -> renderer.accept(matrixStack, vertexConsumerProvider.getBuffer(renderLayer), offset));
//? }
				});
			}
		}

//? if >= 26.4 {
		/*CURRENT_ENTITY_RENDERS.forEach(scheduledEntityRender -> scheduledEntityRender.accept(matrixStack, offset));
*///? }
		CURRENT_TEXT_RENDERS.forEach(scheduledTextRender -> scheduledTextRender.accept(matrixStack, offset));
	}

	/**
	 * Enqueue a set of pre-built {@link NewOptimizedModel} instances to be drawn this frame
	 * at the given transformation and light level. Models are grouped by render stage —
	 * translucent stages drain after opaque stages so transparency sorts correctly.
	 *
	 * @param models                      the pre-built optimised models keyed by render stage
	 * @param storedMatrixTransformations the transform applied at draw time
	 * @param light                       packed lightmap value (block + sky in the low bits)
	 */
	public static void renderModel(Object2ObjectOpenHashMap<RenderStage, ObjectArrayList<NewOptimizedModel>> models, StoredMatrixTransformations storedMatrixTransformations, int light) {
//? if >= 26.4 {
		/*if (IrisShadows.isRendering()) {
			return;
		}
*///? }
		models.forEach((renderStage, newOptimizedModels) -> newOptimizedModels.forEach(newOptimizedModel -> (renderStage.isTranslucent ? MODEL_RENDERS_TRANSLUCENT : MODEL_RENDERS)
			.computeIfAbsent(newOptimizedModel, key -> new Object2ObjectOpenHashMap<>())
			.computeIfAbsent(renderStage, key -> new ObjectArrayList<>())
			.add(new ObjectIntImmutablePair<>(storedMatrixTransformations, light))
		));
	}

	/**
	 * Schedule a vertex-consumer-style draw to run later this frame against the given
	 * {@link QueuedRenderLayer}. Use {@code priority = true} when the draw should land in
	 * front of normal-priority work (e.g. UI overlays drawn over world geometry).
	 *
	 * @param identifier        the texture identifier driving the render layer, or {@code null} to skip
	 * @param priority          {@code true} for the priority bucket, {@code false} for normal
	 * @param queuedRenderLayer the render-layer family to dispatch into
	 * @param scheduledRender   the draw callback invoked during the drain pass
	 */
	public static void scheduleRender(@Nullable ResourceLocation identifier, boolean priority, QueuedRenderLayer queuedRenderLayer, ScheduledRender scheduledRender) {
//? if >= 26.4 {
		/*// Block entities are drawn a second time for the shadows of a shader pack. What they queued for
		// the normal view has been drawn into the shadows by then, and queueing it again would only draw
		// it twice in the next frame. The other methods for queueing do the same.
		if (IrisShadows.isRendering()) {
			return;
		}
*///? }
		if (identifier != null) {
			RENDERS.get(priority ? 1 : 0).get(queuedRenderLayer.ordinal()).computeIfAbsent(identifier, key -> new ObjectArrayList<>()).add(scheduledRender);
		}
	}

	/**
	 * Convenience overload of
	 * {@link #scheduleRender(ResourceLocation, boolean, QueuedRenderLayer, ScheduledRender)}
	 * for draws that aren't keyed to a specific texture (e.g. line / debug renders).
	 */
	public static void scheduleRender(QueuedRenderLayer queuedRenderLayer, ScheduledRender scheduledRender) {
		scheduleRender(EMPTY_IDENTIFIER, false, queuedRenderLayer, scheduledRender);
	}

	/**
	 * Schedule a text render to run later this frame.
	 *
	 * @param scheduledTextRender the draw callback invoked during the drain pass
	 */
	public static void scheduleTextRender(ScheduledTextRender scheduledTextRender) {
//? if >= 26.4 {
		/*if (IrisShadows.isRendering()) {
			return;
		}
*///? }
		TEXT_RENDERS.add(scheduledTextRender);
	}

	/**
	 * Schedule an entity to be drawn later this frame. Kept apart from other draws because from 26.4 an
	 * entity has to be submitted while the game is still accepting submissions, whereas the callbacks
	 * of {@link #scheduleRender} only run once it no longer is.
	 *
	 * @param queuedRenderLayer   the render-layer family to draw alongside, up to 26.1
	 * @param scheduledTextRender the draw callback invoked during the drain pass
	 */
	public static void scheduleEntityRender(QueuedRenderLayer queuedRenderLayer, ScheduledTextRender scheduledTextRender) {
//? if >= 26.4 {
		/*if (!IrisShadows.isRendering()) {
			ENTITY_RENDERS.add(scheduledTextRender);
		}
*///? } else {
		scheduleRender(queuedRenderLayer, (matrixStack, vertexConsumer, offset) -> scheduledTextRender.accept(matrixStack, offset));
//? }
	}

	/**
	 * Drop every queued draw associated with the given identifier from both the pending
	 * and current frame buckets. Called when a dynamic texture is evicted so stale draws
	 * don't reference a disposed texture.
	 */
	public static void cancelRender(ResourceLocation identifier) {
		RENDERS.forEach(renderForPriority -> renderForPriority.forEach(renderForPriorityAndQueuedRenderLayer -> renderForPriorityAndQueuedRenderLayer.remove(identifier)));
		CURRENT_RENDERS.forEach(renderForPriority -> renderForPriority.forEach(renderForPriorityAndQueuedRenderLayer -> renderForPriorityAndQueuedRenderLayer.remove(identifier)));
	}

	/**
	 * Flatten interchange data for a station into the comma-joined display string used by
	 * "Interchange:" signs and PIDS rows.
	 *
	 * @param getInterchanges visitor producing {@code (connectingStationName, colors)} pairs
	 * @return the formatted interchange list, ready to render
	 */
	public static String getInterchangeRouteNames(Consumer<BiConsumer<String, InterchangeColorsForStationName>> getInterchanges) {
		final ObjectArrayList<String> interchangeRouteNames = new ObjectArrayList<>();
		getInterchanges.accept((connectingStationName, interchangeColorsForStationName) -> interchangeColorsForStationName.forEach((color, interchangeRouteNamesForColor) -> interchangeRouteNamesForColor.forEach(interchangeRouteNames::add)));
		return IGui.mergeStationsWithCommas(interchangeRouteNames);
	}

	/**
	 * @return a packed lightmap value that pulses sinusoidally between 0 and 0xF on a
	 * {@link #FLASHING_INTERVAL}-millisecond period. Suitable for signal-light and
	 * door-warning glows.
	 */
	public static int getFlashingLight() {
		final int light = (int) Math.round(((Math.sin(Math.PI * 2 * (getTimerMillis() % FLASHING_INTERVAL) / FLASHING_INTERVAL) + 1) / 2) * 0xF);
		return LightTexture.pack(light, light);
	}

	public static Color getFlashingColor(Color color, int multiplier) {
		final double flashingProgress = ((Math.sin(Math.PI * 2 * (getTimerMillis() % FLASHING_INTERVAL) / FLASHING_INTERVAL) + 1) / 2);
		return new Color(
			(int) (color.getRed() * Math.min(1, flashingProgress * multiplier)),
			(int) (color.getGreen() * Math.min(1, flashingProgress * multiplier)),
			(int) (color.getBlue() * Math.min(1, flashingProgress * multiplier))
		);
	}

	public static int getFlashingColor(int color, int multiplier) {
		return getFlashingColor(new Color(color), multiplier).getRGB();
	}

	private static RenderType getRenderLayer(QueuedRenderLayer queuedRenderLayer, ResourceLocation texture) {
		return switch (queuedRenderLayer) {
			case LIGHT -> MoreRenderLayers.getLight(texture, false);
			case LIGHT_TRANSLUCENT -> MoreRenderLayers.getLight(texture, true);
			case LIGHT_2 -> MoreRenderLayers.getLight2(texture);
			case INTERIOR -> MoreRenderLayers.getInterior(texture);
			case INTERIOR_TRANSLUCENT -> MoreRenderLayers.getInteriorTranslucent(texture);
			case EXTERIOR -> MoreRenderLayers.getExterior(texture);
			case EXTERIOR_TRANSLUCENT -> MoreRenderLayers.getExteriorTranslucent(texture);
			case LINES -> RenderType.lines();
		};
	}

//? if >= 26.4 {
	/*// Nothing can be drawn yet, so this only gathers what drawModels needs later in the frame. The
	// stage alone does not say when that is: it is the render layer that decides whether the
	// game's translucent stage can draw it.
	private static void gatherModelDraws(PoseStack matrixStack, Object2ObjectOpenHashMap<NewOptimizedModel, Object2ObjectOpenHashMap<RenderStage, ObjectArrayList<ObjectIntImmutablePair<StoredMatrixTransformations>>>> modelRenders, Vec3 offset, ObjectArrayList<NewOptimizedModel.Draw> modelDraws, ObjectArrayList<NewOptimizedModel.Draw> modelDrawsTranslucent) {
		modelRenders.forEach((newOptimizedModel, modelsForRenderStage) -> modelsForRenderStage.forEach((renderStage, renderDetails) -> {
			final RenderType renderLayer = MoreRenderLayers.get(renderStage, newOptimizedModel.texture);
			final DynamicUniforms.Transform[] transforms = new DynamicUniforms.Transform[renderDetails.size()];
			for (int i = 0; i < renderDetails.size(); i++) {
				final ObjectIntImmutablePair<StoredMatrixTransformations> renderDetailsEntry = renderDetails.get(i);
				renderDetailsEntry.left().transform(matrixStack, offset);
				transforms[i] = NewOptimizedModel.transformFor(i, matrixStack.last().pose(), renderStage.isFullBrightness ? 1 : (float) renderDetailsEntry.rightInt() / 0xF);
				matrixStack.popPose();
			}
			final NewOptimizedModel.Draw draw = newOptimizedModel.createDraw(renderLayer, transforms);
			if (draw != null) {
				(renderLayer.hasBlending() ? modelDrawsTranslucent : modelDraws).add(draw);
			}
		}));
	}

	// Submits everything solid in this frame once more, this time to be drawn into the shadow map of a
	// shader pack, and returns the models to draw along with it. Lights, text and lines are left out
	// because they lie on something that casts the same shadow, or are not part of the world.
	static ObjectArrayList<NewOptimizedModel.Draw> gatherShadows(PoseStack matrixStack, SubmitNodeStorage submitNodeStorage) {
		final ObjectArrayList<NewOptimizedModel.Draw> modelDraws = new ObjectArrayList<>();
		if (currentCameraRenderState == null) {
			return modelDraws;
		}

		gatherModelDraws(matrixStack, CURRENT_MODEL_RENDERS, currentOffset, modelDraws, modelDraws);
		gatherModelDraws(matrixStack, CURRENT_MODEL_RENDERS_TRANSLUCENT, currentOffset, modelDraws, modelDraws);

		SubmitBufferSource.use(submitNodeStorage, currentCameraRenderState, submitBufferSource -> {
			CURRENT_RENDERS.forEach(rendersForPriority -> {
				for (final QueuedRenderLayer queuedRenderLayer : QUEUED_RENDER_LAYERS) {
					switch (queuedRenderLayer) {
						case INTERIOR, INTERIOR_TRANSLUCENT, EXTERIOR, EXTERIOR_TRANSLUCENT -> rendersForPriority.get(queuedRenderLayer.ordinal()).forEach((key, value) ->
							submitBufferSource.submit(0, getRenderLayer(queuedRenderLayer, key), vertexConsumer -> value.forEach(renderer -> renderer.accept(matrixStack, vertexConsumer, currentOffset)))
						);
						default -> {
						}
					}
				}
			});
			CURRENT_ENTITY_RENDERS.forEach(scheduledEntityRender -> scheduledEntityRender.accept(matrixStack, currentOffset));
		});

		return modelDraws;
	}

	// Draws the models gathered for this frame into a pass the game has open. The stage is given only
	// while the improved transparency option is on.
	public static void drawModels(RenderPass renderPass, @Nullable OitStage oitStage, boolean translucent) {
		(translucent ? MODEL_DRAWS_TRANSLUCENT : MODEL_DRAWS).forEach(draw -> draw.draw(renderPass, oitStage));
	}
*///? } else {
	private static void renderModel(PoseStack matrixStack, Object2ObjectOpenHashMap<NewOptimizedModel, Object2ObjectOpenHashMap<RenderStage, ObjectArrayList<ObjectIntImmutablePair<StoredMatrixTransformations>>>> modelRenders, Vec3 offset) {
		modelRenders.forEach((newOptimizedModel, modelsForRenderStage) -> modelsForRenderStage.forEach((renderStage, renderDetails) -> {
			final ResourceLocation texture = newOptimizedModel.texture;
			final RenderType renderLayer = MoreRenderLayers.get(renderStage, texture);
//? if >= 26.1 {
			/*// The render pass replaces the old setup and clear pair, and owns the batch: the pipeline,
			// vertex buffer and textures are bound once, then every instance writes its own transform
			// uniform and draws. The target is taken from the render layer rather than the main one so
			// that layers drawing elsewhere still land in the right place.
			// Resolved before the pass is opened. The texture manager loads and uploads a texture the
			// first time it is asked for one, and an upload is a command that cannot be issued during a
			// pass: doing it inside took the game down the moment a model with a texture it had not
			// drawn yet came into view, which is what laying the first rail does.
			final AbstractTexture abstractTexture = Minecraft.getInstance().getTextureManager().getTexture(texture);
			// The mesh for the vertex layout the layer reads right now. With a shader pack active that
			// is not the layout the model was built with, and building the missing one uploads, so it
			// too has to happen before the pass is opened.
			newOptimizedModel.prepare(renderLayer);

			final RenderTarget renderTarget = renderLayer.outputTarget().getRenderTarget();
			final GpuTextureView colorTexture = RenderSystem.outputColorTextureOverride == null ? renderTarget.getColorTextureView() : RenderSystem.outputColorTextureOverride;
			final GpuTextureView depthTexture = renderTarget.useDepth ? (RenderSystem.outputDepthTextureOverride == null ? renderTarget.getDepthTextureView() : RenderSystem.outputDepthTextureOverride) : null;

			// Every instance's transform is written in one batch before the pass opens. Writing a
			// uniform maps a buffer, and mapping is another command that cannot be issued during a
			// pass, so walking the matrix stack has to happen out here too and the pass is left holding
			// nothing but the binds and the draws.
			final DynamicUniforms.Transform[] transforms = new DynamicUniforms.Transform[renderDetails.size()];
			for (int i = 0; i < renderDetails.size(); i++) {
				final ObjectIntImmutablePair<StoredMatrixTransformations> renderDetailsEntry = renderDetails.get(i);
				renderDetailsEntry.left().transform(matrixStack, offset);
				transforms[i] = NewOptimizedModel.transformFor(i, matrixStack.last().pose(), renderStage.isFullBrightness ? 1 : (float) renderDetailsEntry.rightInt() / 0xF);
				matrixStack.popPose();
			}
			final GpuBufferSlice[] transformSlices = RenderSystem.getDynamicUniforms().writeTransforms(transforms);

			try (final RenderPass renderPass = RenderSystem.getDevice().createCommandEncoder().createRenderPass(() -> "MTR models", colorTexture, OptionalInt.empty(), depthTexture, OptionalDouble.empty())) {
				newOptimizedModel.begin(renderPass, renderLayer, abstractTexture);
				for (final GpuBufferSlice transformSlice : transformSlices) {
					newOptimizedModel.render(renderPass, transformSlice);
				}
			}
*///? } else {
			renderLayer.setupRenderState();
			newOptimizedModel.begin(RenderSystem.getShader());
			renderDetails.forEach(renderDetailsEntry -> {
				renderDetailsEntry.left().transform(matrixStack, offset);
				newOptimizedModel.render(matrixStack.last().pose(), renderStage.isFullBrightness ? 1 : (float) renderDetailsEntry.rightInt() / 0xF, RenderSystem.getShader());
				matrixStack.popPose();
			});
			renderLayer.clearRenderState();
//? }
		}));
	}
//? }

	private static long getMillisElapsed() {
		final long millisElapsed = MTRClient.getGameMillis() - lastRenderedMillis;
		final long gameMillisElapsed = (long) (MTRClient.getGameTimeDeltaTicks() * 50);
		return Math.abs(gameMillisElapsed - millisElapsed) < 50 ? gameMillisElapsed : millisElapsed;
	}

	@FunctionalInterface
	public interface ScheduledRender {
		/**
		 * Run the deferred draw against the given buffer and offset.
		 *
		 * @param matrixStack    the frame's matrix stack, already positioned for world space
		 * @param vertexConsumer the buffer for the resolved {@code RenderLayer}
		 * @param offset         camera-relative world offset
		 */
		void accept(PoseStack matrixStack, VertexConsumer vertexConsumer, Vec3 offset);
	}

	@FunctionalInterface
	public interface ScheduledTextRender {
		/**
		 * Run the deferred text draw against the given buffer and offset.
		 *
		 * @param matrixStack the frame's matrix stack, already positioned for world space
		 * @param offset      camera-relative world offset
		 */
		void accept(PoseStack matrixStack, Vec3 offset);
	}
}
