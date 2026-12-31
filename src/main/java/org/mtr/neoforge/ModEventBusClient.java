package org.mtr.neoforge;

import net.minecraft.client.KeyMapping;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.minecraft.client.core.registries.ClientRegistries;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.neoforged.neoforge.registries.RegisterEvent;
import net.neoforged.neoforge.client.event.RegisterColorHandlersEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.event.TextureAtlasStitchedEvent;
import net.neoforged.neoforge.event.level.ChunkEvent;
import org.mtr.MTR;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.ObjectArrayList;

import java.util.function.BiConsumer;
import java.util.function.Consumer;

@EventBusSubscriber(modid = MTR.MOD_ID, value = Dist.CLIENT)
public final class ModEventBusClient {

	public static BiConsumer<ClientLevel, ChunkAccess> chunkLoadConsumer = null;
	public static BiConsumer<ClientLevel, ChunkAccess> chunkUnloadConsumer = null;
	public static Runnable resourceReloadRunnable = null;
	public static final ObjectArrayList<Runnable> CLIENT_OBJECTS_TO_REGISTER = new ObjectArrayList<>();
	public static final ObjectArrayList<Consumer<RegisterEvent.RegisterHelper<BlockEntityRendererProvider<?, ?>>>> BLOCK_ENTITY_RENDERERS = new ObjectArrayList<>();
	public static final ObjectArrayList<KeyMapping.Category> KEY_CATEGORIES = new ObjectArrayList<>();
	public static final ObjectArrayList<KeyMapping> KEY_BINDINGS = new ObjectArrayList<>();
	public static final ObjectArrayList<Consumer<RegisterColorHandlersEvent.BlockTintSources>> BLOCK_COLORS = new ObjectArrayList<>();

	@SubscribeEvent
	public static void registerClient(FMLClientSetupEvent event) {
		CLIENT_OBJECTS_TO_REGISTER.forEach(Runnable::run);
	}

	@SubscribeEvent
	public static void chunkLoad(ChunkEvent.Load event) {
		if (chunkLoadConsumer != null && event.getLevel() instanceof ClientLevel clientWorld) {
			chunkLoadConsumer.accept(clientWorld, event.getChunk());
		}
	}

	@SubscribeEvent
	public static void chunkUnload(ChunkEvent.Unload event) {
		if (chunkUnloadConsumer != null && event.getLevel() instanceof ClientLevel clientWorld) {
			chunkUnloadConsumer.accept(clientWorld, event.getChunk());
		}
	}

	// Renderers live in a registry of their own from 26.4. The client registries are filled after the
	// common ones, so every block entity type already has its name by the time this runs.
	@SubscribeEvent
	public static void registerBlockEntityRenderers(RegisterEvent event) {
		event.register(ClientRegistries.BLOCK_ENTITY_RENDERER, registerHelper -> BLOCK_ENTITY_RENDERERS.forEach(consumer -> consumer.accept(registerHelper)));
	}

	@SubscribeEvent
	public static void registerKeyMappings(RegisterKeyMappingsEvent event) {
		KEY_CATEGORIES.forEach(event::registerCategory);
		KEY_BINDINGS.forEach(event::register);
	}

	@SubscribeEvent
	public static void registerBlockColors(RegisterColorHandlersEvent.BlockTintSources event) {
		BLOCK_COLORS.forEach(consumer -> consumer.accept(event));
	}

	@SubscribeEvent
	public static void resourceReload(TextureAtlasStitchedEvent event) {
		if (resourceReloadRunnable != null && event.getAtlas().location().getPath().endsWith("blocks.png")) {
			resourceReloadRunnable.run();
		}
	}
}
