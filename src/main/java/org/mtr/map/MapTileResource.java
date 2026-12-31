package org.mtr.map;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import org.mtr.model.StoredMesh;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.biome.BiomeSpecialEffects;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.material.MapColor;
import org.jspecify.annotations.Nullable;
import com.mojang.blaze3d.platform.NativeImage;
import gg.essential.universal.utils.ReleasedDynamicTexture;
import org.mtr.cache.CachedFileResource;
import org.mtr.libraries.it.unimi.dsi.fastutil.bytes.ByteArrayList;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.ObjectArrayList;
import org.mtr.model.NewOptimizedModel;
import org.mtr.tool.Drawing;

import java.awt.*;
import java.nio.file.Path;
import java.util.Arrays;

public final class MapTileResource extends CachedFileResource {

	// Every pixel used to be a quad in a mesh that stayed on the GPU. Menus can no longer draw such a mesh,
	// so the tile is an image instead, which looks the same.
	@Nullable
	private ReleasedDynamicTexture texture;

	private final Level world;
	private final MapTileProvider.MapType mapType;
	private final int chunkX;
	private final int y;
	private final int chunkZ;

	private static final int LIFESPAN = 3000;
	private static final int WATER_DEPTH_CHECK = 16;

	// See https://github.com/jpenilla/squaremap/blob/master/common/src/main/java/xyz/jpenilla/squaremap/common/data/BiomeColors.java
	private static final ObjectArrayList<Block> GRASS_COLOR_BLOCKS = ObjectArrayList.of(
		Blocks.GRASS_BLOCK,
		Blocks.SHORT_GRASS,
		Blocks.TALL_GRASS,
		Blocks.FERN,
		Blocks.LARGE_FERN,
		Blocks.POTTED_FERN,
		Blocks.SUGAR_CANE
	);
	private static final ObjectArrayList<Block> FOLIAGE_COLOR_BLOCKS = ObjectArrayList.of(
		Blocks.VINE,
		Blocks.OAK_LEAVES,
		Blocks.JUNGLE_LEAVES,
		Blocks.ACACIA_LEAVES,
		Blocks.DARK_OAK_LEAVES,
		Blocks.MANGROVE_LEAVES
	);

	public MapTileResource(Level world, MapTileProvider.MapType mapType, int chunkX, int y, int chunkZ, Path path) {
		super(path, LIFESPAN);
		this.world = world;
		this.mapType = mapType;
		this.chunkX = chunkX;
		this.y = y;
		this.chunkZ = chunkZ;
	}

	@Override
	protected byte @Nullable [] generate(byte @Nullable [] oldData) {
		final ImageConverter imageConverter = new ImageConverter(oldData);

		for (int x = 0; x < MapTileProvider.TILE_SIZE; x++) {
			Integer previousY = null;
			for (int z = -1; z < MapTileProvider.TILE_SIZE; z++) {
				final int blockX = chunkX * MapTileProvider.TILE_SIZE + x;
				final int blockZ = chunkZ * MapTileProvider.TILE_SIZE + z;

				// Only draw for loaded chunks
				if (world.getChunkSource().hasChunk(SectionPos.posToSectionCoord(blockX), SectionPos.posToSectionCoord(blockZ))) {
					// Find appropriate Y level
					final int topY = world.getHeight(Heightmap.Types.MOTION_BLOCKING, blockX, blockZ) - 1;
					final int blockY;
					if (mapType == MapTileProvider.MapType.DYNAMIC && y < topY) {
						int currentY = y;
						while (true) {
							final int minY = world.getMinY();
							if (currentY < minY || !world.isEmptyBlock(new BlockPos(blockX, currentY, blockZ))) {
								break;
							} else {
								currentY--;
							}
						}
						blockY = currentY;
					} else {
						blockY = topY;
					}

					// Shade or highlight based on the previous row's elevation
					final float elevationShadow = previousY == null ? 0 : (blockY > previousY ? 1 : (blockY < previousY ? 0.8F : 0.9F));
					previousY = blockY;

					// If there is no elevation data of the row above, don't draw
					if (elevationShadow == 0 && (z < 0 || imageConverter.hasPixel(x, z))) {
						continue;
					}

					final float newElevationShadow = elevationShadow == 0 ? 0.9F : elevationShadow;
					final BlockPos finalPos = new BlockPos(blockX, blockY, blockZ);

					// Figure out light level
					final float lightLevel;
					if (mapType == MapTileProvider.MapType.DYNAMIC) {
						final BlockPos lightReferencePos = finalPos.above();
						lightLevel = (Math.max(world.getBrightness(LightLayer.BLOCK, lightReferencePos), world.getBrightness(LightLayer.SKY, lightReferencePos)) + 5) / 20F;
					} else {
						lightLevel = 1;
					}

					// Blend and draw pixel
					final Color color = getBlockColor(finalPos);
					final int r = Math.round(color.getRed() * newElevationShadow * lightLevel);
					final int g = Math.round(color.getGreen() * newElevationShadow * lightLevel);
					final int b = Math.round(color.getBlue() * newElevationShadow * lightLevel);
					imageConverter.setPixel(x, z, new Color(r, g, b).getRGB());
				} else {
					previousY = null;
				}
			}
		}

		return imageConverter.modified ? imageConverter.convert() : oldData;
	}

	@Override
	protected void dataUpdated(byte @Nullable [] data) {
		if (data == null) {
			texture = null;
		} else {
			final int[] pixels = new ImageConverter(data).pixels;
			final NativeImage nativeImage = new NativeImage(MapTileProvider.TILE_SIZE, MapTileProvider.TILE_SIZE, true);
			boolean hasPixels = false;

			for (int i = 0; i < pixels.length; i++) {
				if (pixels[i] >>> 24 != 0) {
					nativeImage.setPixel(i % MapTileProvider.TILE_SIZE, i / MapTileProvider.TILE_SIZE, pixels[i]);
					hasPixels = true;
				}
			}

			if (hasPixels) {
				// Uploads the image when it is first drawn, and releases it once it is no longer used
				texture = new ReleasedDynamicTexture(nativeImage);
			} else {
				nativeImage.close();
				texture = null;
			}
		}
	}

	@Nullable
	public ReleasedDynamicTexture getTexture() {
		return texture;
	}

	/**
	 * Get the block colour at the specified position, taking into account grass, foliage, and water colours.
	 * For water, draw some underwater blocks as well.
	 *
	 * @param blockPos the position to get the colour
	 * @return the block colour (RGB)
	 */
	private Color getBlockColor(BlockPos blockPos) {
		final BlockState blockState = world.getBlockState(blockPos);
		final Block block = blockState.getBlock();
		final int defaultColor = blockState.getMapColor(world, blockPos).col;
		final BiomeSpecialEffects biomeEffects = world.getBiome(blockPos).value().getSpecialEffects();

		if (GRASS_COLOR_BLOCKS.contains(block)) {
			return new Color(biomeEffects.grassColorOverride().orElse(defaultColor));
		} else if (FOLIAGE_COLOR_BLOCKS.contains(block)) {
			return new Color(biomeEffects.foliageColorOverride().orElse(defaultColor));
		} else if (block.defaultMapColor() == MapColor.WATER) {
			for (int i = 1; i < WATER_DEPTH_CHECK; i++) {
				final BlockPos checkPos = blockPos.below(i);
				if (world.getBlockState(checkPos).getMapColor(world, checkPos) != MapColor.WATER) {
					return blendColors(getBlockColor(checkPos), WATER_DEPTH_CHECK - i, new Color(biomeEffects.waterColor()), i + WATER_DEPTH_CHECK);
				}
			}
			return new Color(biomeEffects.waterColor());
		} else {
			return new Color(defaultColor);
		}
	}

	private static Color blendColors(Color color1, int weight1, Color color2, int weight2) {
		final int r1 = color1.getRed();
		final int g1 = color1.getGreen();
		final int b1 = color1.getBlue();
		final int r2 = color2.getRed();
		final int g2 = color2.getGreen();
		final int b2 = color2.getBlue();
		final int r = (r1 * weight1 + r2 * weight2) / (weight1 + weight2);
		final int g = (g1 * weight1 + g2 * weight2) / (weight1 + weight2);
		final int b = (b1 * weight1 + b2 * weight2) / (weight1 + weight2);
		return new Color(r, g, b);
	}

	/**
	 * Converts an image to and from a {@code byte} and {@code int} array.
	 * <br/>
	 * Images are mapped to the {@code byte} array as follows:
	 * <br/>
	 * {@code byte[a1, r1, g1, b1, count1, a2, r2, g2, b2, count2, ...]}
	 * <br/>
	 * where {@code count} is how many pixels in a row the colour stretches for.
	 */
	private static class ImageConverter {

		private boolean modified = false;
		private final int[] pixels;

		private static final int BYTES_PER_COLOR = 5;

		private ImageConverter(byte @Nullable [] data) {
			pixels = new int[MapTileProvider.TILE_SIZE * MapTileProvider.TILE_SIZE];
			if (data != null) {
				if (data.length % BYTES_PER_COLOR != 0) {
					throw new IllegalArgumentException("Map tile data has an incomplete entry");
				}

				int pixelIndex = 0;
				for (int sourceIndex = 0; sourceIndex < data.length; sourceIndex += BYTES_PER_COLOR) {
					final int count = (data[sourceIndex + 4] & 0xFF) + 1;
					if (pixelIndex + count > pixels.length) {
						throw new IllegalArgumentException("Map tile data has too many pixels");
					}
					Arrays.fill(pixels, pixelIndex, pixelIndex + count, getInt(data, sourceIndex));
					pixelIndex += count;
				}

				if (pixelIndex != pixels.length) {
					throw new IllegalArgumentException("Map tile data has too few pixels");
				}
			}
		}

		private boolean hasPixel(int x, int y) {
			final int index = x + y * MapTileProvider.TILE_SIZE;
			return pixels[index] != 0;
		}

		private void setPixel(int x, int y, int color) {
			final int index = x + y * MapTileProvider.TILE_SIZE;
			if (color != pixels[index]) {
				pixels[index] = color;
				modified = true;
			}
		}

		private byte[] convert() {
			final ByteArrayList byteArrayList = new ByteArrayList();
			writeImage(pixels, (color, count) -> {
				writeInt(byteArrayList, color);
				byteArrayList.add((byte) count);
			});
			return byteArrayList.toByteArray();
		}
	}
}
