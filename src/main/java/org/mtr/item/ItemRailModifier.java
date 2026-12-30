package org.mtr.item;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.Vec3;
//? if >= 26.1 {
/*import net.minecraft.world.item.component.TooltipDisplay;
*///? }
import org.jspecify.annotations.Nullable;
import org.mtr.MTR;
import org.mtr.block.BlockNode;
import org.mtr.core.data.Position;
import org.mtr.core.data.Rail;
import org.mtr.core.data.TransportMode;
import org.mtr.core.data.TwoPositionsBase;
import org.mtr.core.tool.Angle;
import org.mtr.data.RailType;
import org.mtr.generated.lang.TranslationProvider;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.ObjectArrayList;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.ObjectObjectImmutablePair;
import org.mtr.packet.PacketDeleteData;
import org.mtr.packet.PacketUpdateData;
import org.mtr.packet.PacketUpdateLastRailStyles;
import org.mtr.registry.DataComponentTypes;

import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

public class ItemRailModifier extends ItemNodeModifierBase {

	private final boolean isOneWay;
	@Nullable
	private final RailType railType;

	public ItemRailModifier(Item.Properties settings) {
		super(true, true, true, false, settings);
		isOneWay = false;
		railType = null;
	}

	public ItemRailModifier(boolean forNonContinuousMovementNode, boolean forContinuousMovementNode, boolean forAirplaneNode, boolean isOneWay, RailType railType, Item.Properties settings) {
		super(forNonContinuousMovementNode, forContinuousMovementNode, forAirplaneNode, true, settings);
		this.isOneWay = isOneWay;
		this.railType = railType;
	}

	@Override
//? if >= 26.1 {
/*	public void appendHoverText(ItemStack stack, TooltipContext context, TooltipDisplay tooltipDisplay, Consumer<Component> tooltip, TooltipFlag type) {
*///? } else {
	public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltipList, TooltipFlag type) {
		final Consumer<Component> tooltip = tooltipList::add;
//? }
		if (isConnector && railType != null && railType.canAccelerate) {
			tooltip.accept(TranslationProvider.TOOLTIP_MTR_RAIL_SPEED_LIMIT.getMutableText(railType.speedLimit).withStyle(ChatFormatting.GRAY));
		}
//? if >= 26.1 {
/*		super.appendHoverText(stack, context, tooltipDisplay, tooltip, type);
*///? } else {
		super.appendHoverText(stack, context, tooltipList, type);
//? }
	}

	/**
	 * While a rail is being previewed, sneaking places the missing node at the end of the preview and
	 * connects it. Existing nodes can still be clicked as usual.
	 */
	@Override
	public InteractionResult useOn(UseOnContext context) {
		final Level world = context.getLevel();
		final Player player = context.getPlayer();
		final BlockPos posEnd = context.getItemInHand().get(DataComponentTypes.START_POS.get());
		if (isConnector && railType != null && posEnd != null && player != null && player.isShiftKeyDown() && !(world.getBlockState(context.getClickedPos()).getBlock() instanceof BlockNode)) {
			return player instanceof ServerPlayer serverPlayer ? placeNodeAndConnect(context, posEnd, serverPlayer) : InteractionResult.SUCCESS;
		} else {
			return super.useOn(context);
		}
	}

	@Override
	protected void onConnect(Level world, ItemStack stack, TransportMode transportMode, BlockState stateStart, BlockState stateEnd, BlockPos posStart, BlockPos posEnd, Angle facingStart, Angle facingEnd, @Nullable ServerPlayer player) {
		if (railType != null) {
			final Rail rail = createRail(player == null ? null : player.getUUID(), transportMode, stateStart, stateEnd, posStart, posEnd, facingStart, facingEnd);
			if (rail != null) {
				world.setBlockAndUpdate(posStart, stateStart.setValue(BlockNode.IS_CONNECTED, true));
				world.setBlockAndUpdate(posEnd, stateEnd.setValue(BlockNode.IS_CONNECTED, true));
				PacketUpdateData.sendDirectlyToServerRail((ServerLevel) world, rail);
			} else if (player != null) {
				sendInvalidOrientationMessage(player);
			}
		}
	}

	@Override
	protected void onRemove(Level world, BlockPos posStart, BlockPos posEnd, @Nullable ServerPlayer player) {
		PacketDeleteData.sendDirectlyToServerRailId((ServerLevel) world, TwoPositionsBase.getHexId(MTR.blockPosToPosition(posStart), MTR.blockPosToPosition(posEnd)));
	}

	@Nullable
	public Rail createRail(@Nullable UUID uuid, TransportMode transportMode, BlockState stateStart, BlockState stateEnd, BlockPos posStart, BlockPos posEnd, Angle facingStart, Angle facingEnd) {
		if (railType != null && uuid != null) {
			final boolean isValidContinuousMovement;
			final RailType newRailType;

			if (transportMode.continuousMovement) {
				final Block blockStart = stateStart.getBlock();
				final Block blockEnd = stateEnd.getBlock();

				if (blockStart instanceof BlockNode.BlockContinuousMovementNode && blockEnd instanceof BlockNode.BlockContinuousMovementNode && ((BlockNode.BlockContinuousMovementNode) blockStart).isStation && ((BlockNode.BlockContinuousMovementNode) blockEnd).isStation) {
					isValidContinuousMovement = true;
					newRailType = railType.isSavedRail ? railType : RailType.CABLE_CAR_STATION;
				} else {
					final int differenceX = posEnd.getX() - posStart.getX();
					final int differenceZ = posEnd.getZ() - posStart.getZ();
					isValidContinuousMovement = !railType.isSavedRail && facingStart.isParallel(facingEnd)
						&& ((facingStart == Angle.N || facingStart == Angle.S) && differenceX == 0
						|| (facingStart == Angle.E || facingStart == Angle.W) && differenceZ == 0
						|| (facingStart == Angle.NE || facingStart == Angle.SW) && differenceX == -differenceZ
						|| (facingStart == Angle.SE || facingStart == Angle.NW) && differenceX == differenceZ);
					newRailType = RailType.CABLE_CAR;
				}
			} else {
				isValidContinuousMovement = true;
				newRailType = railType;
			}

			final Position positionStart = MTR.blockPosToPosition(posStart);
			final Position positionEnd = MTR.blockPosToPosition(posEnd);
			final Rail rail = switch (newRailType) {
				case PLATFORM -> Rail.newPlatformRail(
					positionStart, facingStart,
					positionEnd, facingEnd,
					Rail.Shape.QUADRATIC, 0, 0,
					0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0,
					new ObjectArrayList<>(), transportMode
				);
				case SIDING -> Rail.newSidingRail(
					positionStart, facingStart,
					positionEnd, facingEnd,
					Rail.Shape.QUADRATIC, 0, 0,
					0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0,
					new ObjectArrayList<>(), transportMode
				);
				case TURN_BACK -> Rail.newTurnBackRail(
					positionStart, facingStart,
					positionEnd, facingEnd,
					Rail.Shape.QUADRATIC, 0, 0,
					0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0,
					new ObjectArrayList<>(), transportMode
				);
				default -> Rail.newRail(
					positionStart, facingStart,
					positionEnd, facingEnd,
					newRailType.railShape, 0, 0,
					0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0,
					new ObjectArrayList<>(), isOneWay ? 0 : newRailType.speedLimit, newRailType.speedLimit,
					false, false, newRailType.canAccelerate, newRailType == RailType.RUNWAY, newRailType.hasSignal, transportMode
				);
			};

			if (rail.isValid() && isValidContinuousMovement) {
				return PacketUpdateLastRailStyles.SERVER_CACHE.getRailWithLastStyles(uuid, rail);
			}
		}

		return null;
	}

	private InteractionResult placeNodeAndConnect(UseOnContext context, BlockPos posEnd, ServerPlayer player) {
		final Level world = context.getLevel();
		final ItemStack stack = context.getItemInHand();
		final BlockState stateEnd = world.getBlockState(posEnd);

		if (!(stateEnd.getBlock() instanceof BlockNode blockNodeEnd) || !isForNode(blockNodeEnd) || blockNodeEnd.transportMode != getTransportMode(stack)) {
			return InteractionResult.FAIL;
		}

		// Same position as the preview
		final Vec3 hitPos = context.getClickLocation();
		final BlockPos posStart = BlockPos.containing(hitPos.x, hitPos.y, hitPos.z);
		if (!world.getBlockState(posStart).canBeReplaced()) {
			return InteractionResult.FAIL;
		}

		final float angleEnd = BlockNode.getAngle(stateEnd);
		final boolean continuousMovement = blockNodeEnd instanceof BlockNode.BlockContinuousMovementNode;
		final BlockState stateStart = BlockNode.getStateWithAngle(blockNodeEnd.defaultBlockState(), continuousMovement ? angleEnd : player.getYRot())
			.setValue(BlockStateProperties.WATERLOGGED, world.getFluidState(posStart).getType() == Fluids.WATER);
		final ObjectObjectImmutablePair<Angle, Angle> angles = Rail.getAngles(
			MTR.blockPosToPosition(posStart), continuousMovement ? angleEnd : player.getYRot() + 90,
			MTR.blockPosToPosition(posEnd), angleEnd
		);

		final Rail rail = createRail(player.getUUID(), blockNodeEnd.transportMode, stateStart, stateEnd, posStart, posEnd, angles.left(), angles.right());
		if (rail == null) {
			sendInvalidOrientationMessage(player);
			return InteractionResult.FAIL;
		}

		if (!world.setBlockAndUpdate(posStart, stateStart.setValue(BlockNode.IS_CONNECTED, true))) {
			return InteractionResult.FAIL;
		}

		world.setBlockAndUpdate(posEnd, stateEnd.setValue(BlockNode.IS_CONNECTED, true));
		PacketUpdateData.sendDirectlyToServerRail((ServerLevel) world, rail);
		stack.remove(DataComponentTypes.START_POS.get());
		stack.remove(DataComponentTypes.TRANSPORT_MODE.get());
		return InteractionResult.SUCCESS;
	}

	private static void sendInvalidOrientationMessage(ServerPlayer player) {
//? if >= 26.1 {
/*		player.sendOverlayMessage(TranslationProvider.GUI_MTR_INVALID_ORIENTATION.getText());
*///? } else {
		player.displayClientMessage(TranslationProvider.GUI_MTR_INVALID_ORIENTATION.getText(), true);
//? }
	}
}
