package org.mtr.block;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.world.entity.InsideBlockEffectApplier;
import org.mtr.data.TicketSystem;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.Object2ObjectOpenHashMap;
import org.mtr.registry.SoundEvents;

import java.util.UUID;

public class BlockTicketBarrier extends Block {

	private final boolean isEntrance;
	/**
	 * The player that each open gate was opened for. Only that player closes the gate by walking through, otherwise someone in front of them would close it and they would be charged again.
	 * There is no entry for a gate that was already open when the world was loaded.
	 */
	private final Object2ObjectOpenHashMap<GlobalPos, UUID> openedFor = new Object2ObjectOpenHashMap<>();

	private static final int CLOSE_DELAY_TICKS = 40;
	private static final double BAR_HALF_THICKNESS = 1 / 16D;

	public static final EnumProperty<TicketSystem.EnumTicketBarrierOpen> OPEN = EnumProperty.create("open", TicketSystem.EnumTicketBarrierOpen.class);

	public BlockTicketBarrier(BlockBehaviour.Properties settings, boolean isEntrance) {
		super(settings.lightLevel(blockState -> 5));
		this.isEntrance = isEntrance;
	}

	@Override
	public void entityInside(BlockState state, Level world, BlockPos blockPos, Entity entity, InsideBlockEffectApplier effectApplier, boolean isPrecise) {
		if (!world.isClientSide() && entity instanceof Player) {
			final Direction facing = IBlock.getStatePropertySafe(state, BlockStateProperties.HORIZONTAL_FACING);
			final Vec3 playerPosRotated = entity.position().subtract(blockPos.getX() + 0.5, 0, blockPos.getZ() + 0.5).yRot((float) Math.toRadians(facing.toYRot()));
			final TicketSystem.EnumTicketBarrierOpen open = IBlock.getStatePropertySafe(state, OPEN);

			if ((open == TicketSystem.EnumTicketBarrierOpen.OPEN || open == TicketSystem.EnumTicketBarrierOpen.OPEN_CONCESSIONARY) && playerPosRotated.z > 0) {
				// Wait until the player is clear of the bar, otherwise someone could push them back through the closed gate and they would be charged again
				if (playerPosRotated.z > BAR_HALF_THICKNESS + entity.getBbWidth() / 2 && isOpenedFor(world, blockPos, entity)) {
					openedFor.remove(GlobalPos.of(world.dimension(), blockPos));
					world.setBlockAndUpdate(blockPos, state.setValue(OPEN, TicketSystem.EnumTicketBarrierOpen.CLOSED));
				}
			} else if (open == TicketSystem.EnumTicketBarrierOpen.CLOSED && playerPosRotated.z < 0) {
				final BlockPos blockPosCopy = new BlockPos(blockPos.getX(), blockPos.getY(), blockPos.getZ());
				world.setBlockAndUpdate(blockPosCopy, state.setValue(OPEN, TicketSystem.EnumTicketBarrierOpen.PENDING));
				// Also closes the gate if the simulator never answers
				world.scheduleTick(blockPosCopy, this, CLOSE_DELAY_TICKS);
				TicketSystem.passThrough(
					world, blockPosCopy, (Player) entity,
					isEntrance, !isEntrance,
					SoundEvents.TICKET_BARRIER.get(), SoundEvents.TICKET_BARRIER_CONCESSIONARY.get(),
					SoundEvents.TICKET_BARRIER.get(), SoundEvents.TICKET_BARRIER_CONCESSIONARY.get(),
					null,
					false,
					newOpen -> {
						final BlockState newState = world.getBlockState(blockPosCopy);
						final GlobalPos globalPos = GlobalPos.of(world.dimension(), blockPosCopy);
						if (newOpen == TicketSystem.EnumTicketBarrierOpen.CLOSED || !newState.is(this)) {
							openedFor.remove(globalPos);
						} else {
							openedFor.put(globalPos, entity.getUUID());
						}
						if (newState.is(this)) {
							world.setBlockAndUpdate(blockPosCopy, newState.setValue(OPEN, newOpen));
							world.scheduleTick(blockPosCopy, this, CLOSE_DELAY_TICKS);
						}
					}
				);
			} else if (open == TicketSystem.EnumTicketBarrierOpen.PENDING) {
				// Does nothing if a tick is already scheduled; otherwise recovers a gate that was saved while pending
				world.scheduleTick(blockPos, this, CLOSE_DELAY_TICKS);
			}
		}
	}

	@Override
	public void tick(BlockState state, ServerLevel world, BlockPos pos, RandomSource random) {
		if (IBlock.getStatePropertySafe(state, OPEN) == TicketSystem.EnumTicketBarrierOpen.CLOSED) {
			return;
		}

		if (world.getEntitiesOfClass(Player.class, new AABB(pos), player -> !player.isSpectator() && isOpenedFor(world, pos, player)).isEmpty()) {
			openedFor.remove(GlobalPos.of(world.dimension(), pos));
			world.setBlockAndUpdate(pos, state.setValue(OPEN, TicketSystem.EnumTicketBarrierOpen.CLOSED));
		} else {
			// Closing the gate on a player who hasn't walked through yet would charge them again
			world.scheduleTick(pos, this, CLOSE_DELAY_TICKS);
		}
	}

	/**
	 * @return whether the gate was opened for this entity, or {@code true} if that isn't known
	 */
	private boolean isOpenedFor(Level world, BlockPos blockPos, Entity entity) {
		final UUID uuid = openedFor.get(GlobalPos.of(world.dimension(), blockPos));
		return uuid == null || uuid.equals(entity.getUUID());
	}

	@Override
	public BlockState getStateForPlacement(BlockPlaceContext ctx) {
		return defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, ctx.getHorizontalDirection()).setValue(OPEN, TicketSystem.EnumTicketBarrierOpen.CLOSED);
	}

	@Override
	public VoxelShape getShape(BlockState state, BlockGetter world, BlockPos pos, CollisionContext context) {
		final Direction facing = IBlock.getStatePropertySafe(state, BlockStateProperties.HORIZONTAL_FACING);
		return IBlock.getVoxelShapeByDirection(12, 0, 0, 16, 15, 16, facing);
	}

	@Override
	public VoxelShape getCollisionShape(BlockState state, BlockGetter world, BlockPos pos, CollisionContext context) {
		final Direction facing = IBlock.getStatePropertySafe(state, BlockStateProperties.HORIZONTAL_FACING);
		final TicketSystem.EnumTicketBarrierOpen open = IBlock.getStatePropertySafe(state, OPEN);
		final VoxelShape base = IBlock.getVoxelShapeByDirection(15, 0, 0, 16, 24, 16, facing);
		return open == TicketSystem.EnumTicketBarrierOpen.OPEN || open == TicketSystem.EnumTicketBarrierOpen.OPEN_CONCESSIONARY ? base : Shapes.or(IBlock.getVoxelShapeByDirection(0, 0, 7, 16, 24, 9, facing), base);
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(BlockStateProperties.HORIZONTAL_FACING);
		builder.add(OPEN);
	}
}
