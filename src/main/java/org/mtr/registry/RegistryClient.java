package org.mtr.registry;

import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.core.BlockPos;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.color.block.BlockTintSource;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.world.level.block.state.BlockState;
import java.util.List;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import org.mtr.packet.CustomPacketC2S;
import org.mtr.packet.PacketBufferReceiver;
import org.mtr.packet.PacketBufferSender;
import org.mtr.packet.PacketHandler;

import java.nio.file.Path;
import java.util.Arrays;
import java.util.function.Function;
import java.util.function.ToIntFunction;

import net.minecraft.core.registries.BuiltInRegistries;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;
import net.neoforged.fml.loading.FMLPaths;
import org.mtr.neoforge.ModEventBus;
import org.mtr.neoforge.ModEventBusClient;

public final class RegistryClient {

	// The provider names the render state it produces as well as the block entity it draws.
	public static <T extends BlockEntity, U extends T, S extends BlockEntityRenderState> void registerBlockEntityRenderer(ObjectHolder<BlockEntityType<U>> blockEntityType, BlockEntityRendererProvider<T, S> factory) {
		// The game links a renderer to its block entity type by giving both the same name.
		ModEventBusClient.BLOCK_ENTITY_RENDERERS.add(registerHelper -> registerHelper.register(BuiltInRegistries.BLOCK_ENTITY_TYPE.getKey(blockEntityType.get()), factory));
	}

	/**
	 * The layer a block is drawn in. Named here rather than taken as a Minecraft render type because
	 * from 26.1 it is not a runtime choice at all.
	 */
	public enum BlockRenderLayer {
		CUTOUT, TRANSLUCENT
	}

	/**
	 * Declares the layer a block is drawn in.
	 *
	 * <p>From 26.1 this does nothing. A block declares its own layer through
	 * the {@code render_type} field of its model instead. The calls are left in place so that the
	 * intent stays visible in one list.</p>
	 */
	public static void registerBlockRenderType(BlockRenderLayer blockRenderLayer, ObjectHolder<Block> block) {
		// Declared in the block model rather than here.
	}

	/**
	 * The directory the game is running in.
	 *
	 * <p>Asked of the loader rather than of Minecraft, because the mod is constructed before
	 * Minecraft is. On 26.1 client mod loading begins several hundred instructions ahead of the
	 * client itself being built, so reading the directory off the client instance during
	 * construction reads a field off null. Both loaders know the directory from the start.</p>
	 */
	public static Path getGameDirectory() {
		return FMLPaths.GAMEDIR.get();
	}

	public static void registerKeyBinding(KeyMapping keyBinding) {
		ModEventBusClient.KEY_BINDINGS.add(keyBinding);
	}

	// Takes the position-to-colour function rather than a Minecraft interface, because that
	// interface changed shape in 26.1: BlockColor's single method carried a tint index and a
	// position, while BlockTintSource splits into a positionless colour and a colourInWorld. Both
	// are built from the same function here, and the positionless case passes null, which the
	// station colour lookup already answers with its own default.

	// Built here rather than at each registration site so the version guard sits outside the
	// per-loader blocks. A guard nested inside a commented-out block cannot be parsed.
	private static BlockTintSource createTintSource(ToIntFunction<BlockPos> blockColorProvider) {
		return new BlockTintSource() {
			@Override
			public int color(BlockState blockState) {
				return blockColorProvider.applyAsInt(null);
			}

			@Override
			public int colorInWorld(BlockState blockState, BlockAndTintGetter blockRenderView, BlockPos blockPos) {
				return blockColorProvider.applyAsInt(blockPos);
			}
		};
	}
	@SafeVarargs
	public static void registerBlockColors(ToIntFunction<BlockPos> blockColorProvider, ObjectHolder<Block>... blocks) {
		ModEventBusClient.BLOCK_COLORS.add(event -> event.register(List.of(createTintSource(blockColorProvider)), Arrays.stream(blocks).map(ObjectHolder::get).toArray(Block[]::new)));
	}

	public static void setupPackets() {
		RegistryServer.s2cClientHandler = (customPacketS2C, context) -> PacketBufferReceiver.receive(customPacketS2C.buffer(), packetBufferReceiver -> {
			final Function<PacketBufferReceiver, ? extends PacketHandler> getInstance = ModEventBus.PACKETS.get(packetBufferReceiver.readString());
			if (getInstance != null) {
				getInstance.apply(packetBufferReceiver).runClient();
			}
		}, Minecraft.getInstance()::execute);
	}

	public static <T extends PacketHandler> void sendPacketToServer(T data) {
		final PacketBufferSender packetBufferSender = new PacketBufferSender();
		packetBufferSender.writeString(data.getClass().getName());
		data.write(packetBufferSender);
		packetBufferSender.send(bytes -> ClientPacketDistributor.sendToServer(new CustomPacketC2S(bytes)), Minecraft.getInstance()::execute);
	}
}
