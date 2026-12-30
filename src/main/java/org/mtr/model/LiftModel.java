package org.mtr.model;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexFormat;
import gg.essential.universal.UMatrixStack;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.resources.Identifier;
import org.mtr.core.data.Lift;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.Object2ObjectOpenHashMap;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.ObjectArrayList;
import org.mtr.registry.UConverters;
import org.mtr.render.GuiBufferSource;
import org.mtr.render.MainRenderer;
import org.mtr.render.StoredMatrixTransformations;
import org.mtr.resource.RenderStage;
import org.mtr.tool.Drawing;
import org.mtr.tool.ReleasedDynamicTextureRegistry;

import java.awt.*;
import java.util.function.Consumer;

/**
 * The car of a lift, assembled from a fixed set of pieces to fit the dimensions chosen in the lift
 * customization screen.
 *
 * <p>Pieces are laid out on a grid of whole blocks: a middle piece for each block of floor and
 * ceiling, edge and corner pieces around them, and a doorway two blocks wide in the front wall (and
 * in the back wall if the lift is double-sided). Lifts taller than two blocks get rows of half-block
 * wall pieces on top.</p>
 *
 * <p>Each combination of dimensions and texture is built once and kept. Only the door leaves move, so
 * they are separate meshes that are translated when drawn.</p>
 *
 * <p>Must be used on the render thread, because building a model uploads vertex buffers.</p>
 */
public final class LiftModel {

	private final Object2ObjectOpenHashMap<RenderStage, ObjectArrayList<NewOptimizedModel>> car;
	private final ObjectArrayList<DoorLeaf> doorLeaves = new ObjectArrayList<>();
	private final ObjectArrayList<NewOptimizedModelGroup> previewGroups = new ObjectArrayList<>();

	private static final Object2ObjectOpenHashMap<Key, LiftModel> CACHE = new Object2ObjectOpenHashMap<>();
	private static final Object2ObjectOpenHashMap<Identifier, ReleasedDynamicTextureRegistry.Holder> PREVIEW_TEXTURES = new Object2ObjectOpenHashMap<>();
	private static final int TEXTURE_SIZE = 128;
	private static final int PIXELS_PER_BLOCK = 16;
	private static final int HALF_BLOCK = PIXELS_PER_BLOCK / 2;
	/**
	 * The height already covered by the main pieces, in half blocks
	 */
	private static final int BASE_HEIGHT = 4;
	/**
	 * How far a door leaf slides when fully open, in blocks
	 */
	private static final float DOOR_MAX = 0.75F;

	private static final float FRONT = (float) Math.PI;
	private static final float BACK = 0;
	private static final float LEFT = (float) -Math.PI / 2;
	private static final float RIGHT = (float) Math.PI / 2;

	private static final Box[] LIGHT = {new Box(79, 28, -8, -32.5F, -8, 16, 0, 16)};

	private static final Pieces INTERIOR = new Pieces(
		// Floor and ceiling
		new Box[]{new Box(0, 34, -8, 0, -8, 16, 0, 16)},
		new Box[]{new Box(79, 44, -8, -32, -8, 16, 0, 16)},
		// Edge
		new Box[]{
			new Box(18, 44, -4, 0, -8, 8, 0, 6),
			new Box(76, 33, -4, -32, -3, 8, 32, 1),
			new Box(28, 52, -4, -13, -4, 8, 1, 1),
			new Box(26, 50, -4, -2, -4, 8, 1, 1),
		},
		new Box[]{new Box(76, 33, -4, -40, -3, 8, 8, 1)},
		new Box[]{new Box(97, 44, -4, -32, -8, 8, 0, 6)},
		// Corner
		new Box[]{
			new Box(20, 44, 2, 0, -8, 6, 0, 6),
			new Box(112, 62, 3, -32, -3, 5, 32, 1),
			new Box(29, 52, 5, -13, -4, 3, 1, 1),
			new Box(27, 50, 5, -2, -4, 3, 1, 1),
			new Box(104, 68, 2, -32, -3, 1, 32, 1),
			new Box(36, 50, -8, -2, -4, 3, 1, 1, LEFT),
			new Box(38, 52, -8, -13, -4, 3, 1, 1, LEFT),
			new Box(112, 62, -8, -32, -3, 5, 32, 1, LEFT),
		},
		new Box[]{
			new Box(112, 62, 3, -40, -3, 5, 8, 1),
			new Box(104, 68, 2, -40, -3, 1, 8, 1),
			new Box(112, 62, -8, -40, -3, 5, 8, 1, LEFT),
		},
		new Box[]{new Box(99, 44, 2, -32, -8, 6, 0, 6)},
		// Doorway
		new Box[]{
			new Box(90, 66, -16, -32, 4, 4, 32, 3),
			new Box(14, 84, 12, -32, 4, 4, 32, 3),
			new Box(20, 101, -16, 0, 0, 32, 0, 8),
		},
		new Box[]{new Box(48, 0, -16, -40, 4, 32, 8, 3)},
		new Box[]{new Box(20, 101, -16, -32, 0, 32, 0, 8)},
		new Box[]{new Box(52, 68, -12, -32, 6, 12, 32, 0)},
		new Box[]{new Box(28, 68, 0, -32, 6, 12, 32, 0)},
		// Side walls next to the doorway, for lifts that are too narrow to have corners there
		new Box[]{
			new Box(108, 95, 0, -32, 13, 4, 32, 1, LEFT),
			new Box(30, 50, 0, -2, 12, 4, 1, 1, LEFT),
			new Box(32, 52, 0, -13, 12, 4, 1, 1, LEFT),
			new Box(108, 95, -4, -32, 13, 4, 32, 1, RIGHT),
			new Box(30, 50, -4, -2, 12, 4, 1, 1, RIGHT),
			new Box(32, 52, -4, -13, 12, 4, 1, 1, RIGHT),
		},
		new Box[]{
			new Box(108, 95, 0, -40, 13, 4, 8, 1, LEFT),
			new Box(108, 95, -4, -40, 13, 4, 8, 1, RIGHT),
		}
	);

	/**
	 * The outside of the floor, ceiling and doorways. The walls are closed boxes that belong to the
	 * interior, so they need nothing here.
	 */
	private static final Pieces EXTERIOR = new Pieces(
		// Floor and ceiling
		new Box[]{new Box(0, 17, -8, 0, -8, 16, 1, 16)},
		new Box[]{new Box(0, 0, -8, -33, -8, 16, 1, 16)},
		// Edge
		new Box[]{new Box(18, 27, -4, 0, -8, 8, 1, 6)},
		new Box[0],
		new Box[]{new Box(18, 10, -4, -33, -8, 8, 1, 6)},
		// Corner
		new Box[]{new Box(20, 27, 2, 0, -8, 6, 1, 6)},
		new Box[0],
		new Box[]{new Box(20, 10, 2, -33, -8, 6, 1, 6)},
		// Doorway
		new Box[]{
			new Box(0, 84, -16, -32, 4, 4, 32, 3),
			new Box(76, 66, 12, -32, 4, 4, 32, 3),
			new Box(28, 109, -16, 0, 0, 32, 1, 8),
		},
		new Box[]{new Box(48, 17, -16, -40, 5, 32, 8, 3)},
		new Box[]{new Box(0, 119, -16, -33, 0, 32, 1, 8)},
		new Box[]{new Box(0, 50, -12, -32, 6, 12, 32, 2)},
		new Box[]{new Box(48, 34, 0, -32, 6, 12, 32, 2)},
		new Box[0],
		new Box[0]
	);

	private LiftModel(Key key) {
		final NewOptimizedModelGroup carGroup = new NewOptimizedModelGroup();
		add(carGroup, RenderStage.LIGHT, key.texture, builder -> forEachMiddle(key, (x, z) -> builder.add(LIGHT, x, builder.ceilingY, z, 0)), key);
		add(carGroup, RenderStage.INTERIOR, key.texture, builder -> addCar(builder, INTERIOR, key), key);
		add(carGroup, RenderStage.EXTERIOR, key.texture, builder -> addCar(builder, EXTERIOR, key), key);
		car = carGroup.build(com.mojang.renderpearl.api.pipeline.PrimitiveTopology.QUADS);
		previewGroups.add(carGroup);

		final int doorZ = (key.depth - 1) * HALF_BLOCK;
		// The front is turned around, so its left leaf is on the other side
		addDoorLeaf(key, true, -doorZ, FRONT, true, 1);
		addDoorLeaf(key, false, -doorZ, FRONT, true, -1);
		if (key.isDoubleSided) {
			addDoorLeaf(key, true, doorZ, BACK, false, -1);
			addDoorLeaf(key, false, doorZ, BACK, false, 1);
		}
	}

	/**
	 * Get the model for a lift, building it if this is the first lift with its dimensions and texture.
	 */
	public static LiftModel get(Lift lift, Identifier texture) {
		return get(lift.getHeight(), lift.getWidth(), lift.getDepth(), lift.getIsDoubleSided(), texture);
	}

	/**
	 * Get the model for the given dimensions, building it if this is the first time they are used.
	 */
	public static LiftModel get(double height, double width, double depth, boolean isDoubleSided, Identifier texture) {
		return CACHE.computeIfAbsent(new Key(
			(int) Math.round(height * 2),
			(int) Math.round(width),
			(int) Math.round(depth),
			isDoubleSided,
			texture
		), LiftModel::new);
	}

	/**
	 * Schedule the lift car to be drawn this frame.
	 *
	 * @param storedMatrixTransformations the transformations from {@link org.mtr.render.RenderVehicles#getStoredMatrixTransformations}
	 * @param light                       the light level at the lift, for the outside
	 * @param frontDoorValue              how far the front doors are open, from 0 to 1
	 * @param backDoorValue               how far the back doors are open, from 0 to 1
	 */
	public void render(StoredMatrixTransformations storedMatrixTransformations, int light, double frontDoorValue, double backDoorValue) {
		final StoredMatrixTransformations carTransformations = storedMatrixTransformations.copy();
		// Stored vertices are turned around the X axis when written, so turn them back
		carTransformations.add(matrixStack -> Drawing.rotateXDegrees(matrixStack, 180));
		MainRenderer.renderModel(car, carTransformations, light);

		doorLeaves.forEach(doorLeaf -> {
			final float offset = (float) Math.clamp(doorLeaf.isFront ? frontDoorValue : backDoorValue, 0, 1) * DOOR_MAX * doorLeaf.direction;
			final StoredMatrixTransformations doorTransformations = carTransformations.copy();
			doorTransformations.add(matrixStack -> matrixStack.translate(offset, 0, 0));
			MainRenderer.renderModel(doorLeaf.models, doorTransformations, light);
		});
	}

	/**
	 * Draw the lift car into a menu straight away, with its doors closed. The origin is the middle of
	 * the floor. Models in the world are drawn from the GPU at the end of the frame, which is not
	 * possible in a menu, so the vertices are written out instead.
	 */
	public void renderPreview(PoseStack matrixStack) {
		final UMatrixStack uMatrixStack = UConverters.convert(matrixStack);
		previewGroups.forEach(previewGroup -> previewGroup.forEach((renderStage, texture, storedVertexDataList) -> GuiBufferSource.draw(
			PREVIEW_TEXTURES.computeIfAbsent(texture, ReleasedDynamicTextureRegistry.INSTANCE::create).get().getGpuTextureView(),
			GuiBufferSource.NEAREST_SAMPLER,
			vertexConsumer -> storedVertexDataList.forEach(storedVertexData -> {
				final float brightness = renderStage == RenderStage.LIGHT ? 1 : getPreviewBrightness(storedVertexData);
				vertexConsumer
					.pos(uMatrixStack, storedVertexData.x(), storedVertexData.y(), storedVertexData.z())
					.tex(storedVertexData.u(), storedVertexData.v())
					.color(new Color(brightness, brightness, brightness))
					.endVertex();
			})
		)));
	}

	/**
	 * Shade each side differently, like blocks in the world, so that the shape can be made out.
	 */
	private static float getPreviewBrightness(StoredVertexData storedVertexData) {
		if (Math.abs(storedVertexData.normalY()) > 0.5F) {
			return storedVertexData.normalY() > 0 ? 1 : 0.5F;
		} else {
			return Math.abs(storedVertexData.normalZ()) > 0.5F ? 0.8F : 0.6F;
		}
	}

	private void addDoorLeaf(Key key, boolean isLeft, int z, float rotation, boolean isFront, int direction) {
		final NewOptimizedModelGroup doorGroup = new NewOptimizedModelGroup();
		add(doorGroup, RenderStage.INTERIOR, key.texture, builder -> builder.add(isLeft ? INTERIOR.doorLeft : INTERIOR.doorRight, 0, 0, z, rotation), key);
		add(doorGroup, RenderStage.EXTERIOR, key.texture, builder -> builder.add(isLeft ? EXTERIOR.doorLeft : EXTERIOR.doorRight, 0, 0, z, rotation), key);
		previewGroups.add(doorGroup);
		doorLeaves.add(new DoorLeaf(doorGroup.build(com.mojang.renderpearl.api.pipeline.PrimitiveTopology.QUADS), isFront, direction));
	}

	private static void addCar(Builder builder, Pieces pieces, Key key) {
		final int halfWidth = key.width * HALF_BLOCK;
		final int halfDepth = key.depth * HALF_BLOCK;

		forEachMiddle(key, (x, z) -> {
			builder.add(pieces.floor, x, 0, z, 0);
			builder.add(pieces.ceiling, x, builder.ceilingY, z, 0);
		});

		// Side walls
		for (int i = 1; i < key.depth; i++) {
			final int z = i * PIXELS_PER_BLOCK - halfDepth;
			for (int offset = -4; offset <= 4; offset += HALF_BLOCK) {
				builder.addEdge(pieces, -halfWidth, z + offset, LEFT);
				builder.addEdge(pieces, halfWidth, z + offset, RIGHT);
			}
		}

		// Back wall, if there is no doorway
		if (!key.isDoubleSided) {
			for (int i = 1; i < key.width; i++) {
				final int x = i * PIXELS_PER_BLOCK - halfWidth;
				builder.addEdge(pieces, x - 4, halfDepth, BACK);
				builder.addEdge(pieces, x + 4, halfDepth, BACK);
			}
		}

		// Corners, unless the doorway takes up the entire wall
		if (key.width > 2 || !key.isDoubleSided) {
			builder.addCorner(pieces, -halfWidth, halfDepth, BACK);
			builder.addCorner(pieces, halfWidth, halfDepth, RIGHT);
		}
		if (key.width > 2) {
			builder.addCorner(pieces, -halfWidth, -halfDepth, LEFT);
			builder.addCorner(pieces, halfWidth, -halfDepth, FRONT);
		}

		addDoorway(builder, pieces, key, -1, FRONT);
		if (key.isDoubleSided) {
			addDoorway(builder, pieces, key, 1, BACK);
		}
	}

	private static void addDoorway(Builder builder, Pieces pieces, Key key, int side, float rotation) {
		final int doorZ = side * (key.depth - 1) * HALF_BLOCK;
		builder.add(pieces.doorway, 0, 0, doorZ, rotation);
		builder.addWall(pieces.doorwayWall, 0, doorZ, rotation);
		builder.add(pieces.doorwayCeiling, 0, builder.ceilingY, doorZ, rotation);

		if (key.width == 2) {
			builder.add(pieces.patch, 0, 0, doorZ, rotation);
			builder.addWall(pieces.patchWall, 0, doorZ, rotation);
		}

		// The rest of the wall on both sides of the doorway
		for (int i = 1; i < key.width - 2; i++) {
			final int x = (key.width - i) * HALF_BLOCK - 4;
			builder.addEdge(pieces, -x, side * key.depth * HALF_BLOCK, rotation);
			builder.addEdge(pieces, x, side * key.depth * HALF_BLOCK, rotation);
		}
	}

	private static void forEachMiddle(Key key, PositionConsumer consumer) {
		for (int i = 1; i < key.width; i++) {
			for (int j = 1; j < key.depth; j++) {
				consumer.accept(i * PIXELS_PER_BLOCK - key.width * HALF_BLOCK, j * PIXELS_PER_BLOCK - key.depth * HALF_BLOCK);
			}
		}
	}

	private static void add(NewOptimizedModelGroup newOptimizedModelGroup, RenderStage renderStage, Identifier texture, Consumer<Builder> consumer, Key key) {
		final Builder builder = new Builder(Math.max(0, key.height - BASE_HEIGHT));
		consumer.accept(builder);
		newOptimizedModelGroup.add(renderStage, texture, storedVertexDataList -> StoredVertexData.write(builder.root.bake(TEXTURE_SIZE, TEXTURE_SIZE), storedVertexDataList), new ObjectArrayList<>());
	}

	/**
	 * @param height the height in half blocks
	 */
	private record Key(int height, int width, int depth, boolean isDoubleSided, Identifier texture) {
	}

	/**
	 * @param direction which way the leaf slides along the X axis when opening
	 */
	private record DoorLeaf(Object2ObjectOpenHashMap<RenderStage, ObjectArrayList<NewOptimizedModel>> models, boolean isFront, int direction) {
	}

	private record Box(int u, int v, float x, float y, float z, int sizeX, int sizeY, int sizeZ, float rotation) {

		private Box(int u, int v, float x, float y, float z, int sizeX, int sizeY, int sizeZ) {
			this(u, v, x, y, z, sizeX, sizeY, sizeZ, 0);
		}
	}

	/**
	 * All pieces for one render stage. The wall pieces are the rows added above the main piece.
	 */
	private record Pieces(
		Box[] floor, Box[] ceiling,
		Box[] edge, Box[] edgeWall, Box[] edgeCeiling,
		Box[] corner, Box[] cornerWall, Box[] cornerCeiling,
		Box[] doorway, Box[] doorwayWall, Box[] doorwayCeiling, Box[] doorLeft, Box[] doorRight,
		Box[] patch, Box[] patchWall
	) {
	}

	@FunctionalInterface
	private interface PositionConsumer {
		void accept(int x, int z);
	}

	private static final class Builder {

		private int partCount;
		private final PartDefinition root = new MeshDefinition().getRoot();
		private final int wallRows;
		private final int ceilingY;

		private Builder(int wallRows) {
			this.wallRows = wallRows;
			ceilingY = -wallRows * HALF_BLOCK;
		}

		private void add(Box[] boxes, float x, float y, float z, float rotation) {
			for (final Box box : boxes) {
				root.addOrReplaceChild(
					"part_" + partCount++,
					CubeListBuilder.create().texOffs(box.u, box.v).addBox(box.x, box.y, box.z, box.sizeX, box.sizeY, box.sizeZ),
					PartPose.offsetAndRotation(x, y, z, 0, rotation + box.rotation, 0)
				);
			}
		}

		private void addWall(Box[] boxes, float x, float z, float rotation) {
			for (int i = 0; i < wallRows; i++) {
				add(boxes, x, -i * HALF_BLOCK, z, rotation);
			}
		}

		private void addEdge(Pieces pieces, float x, float z, float rotation) {
			add(pieces.edge, x, 0, z, rotation);
			addWall(pieces.edgeWall, x, z, rotation);
			add(pieces.edgeCeiling, x, ceilingY, z, rotation);
		}

		private void addCorner(Pieces pieces, float x, float z, float rotation) {
			add(pieces.corner, x, 0, z, rotation);
			addWall(pieces.cornerWall, x, z, rotation);
			add(pieces.cornerCeiling, x, ceilingY, z, rotation);
		}
	}
}
