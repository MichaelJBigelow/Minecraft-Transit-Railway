package org.mtr.map;

import org.mtr.model.StoredMesh;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;
//? if >= 26.4 {
/*import gg.essential.universal.utils.ReleasedDynamicTexture;
*///? }
import org.mtr.MTR;
import org.mtr.cache.CachedFileProvider;

import java.util.Locale;

/**
 * This class generates image tiles that can be used in the Dashboard or the Transport System Map.
 * Tiles are bigger than one chunk but are updated regularly.
 * Shading is done similarly to Squaremap's rendering.
 */
public final class MapTileProvider extends CachedFileProvider<MapTileResource> {

	private final Level world;
	private final MapType mapType;

	public static final int TILE_SIZE = 256;

	public MapTileProvider(Level world, String uniqueWorldId, MapType mapType) {
		super(Minecraft.getInstance().gameDirectory.toPath().resolve("config/cache/map").resolve(uniqueWorldId).resolve(MTR.getWorldId(world)));
		this.world = world;
		this.mapType = mapType;
	}

	@Nullable
//? if >= 26.4 {
	/*public ReleasedDynamicTexture getTile(BlockPos blockPos) {
*///? } else {
	public StoredMesh getTile(BlockPos blockPos) {
//? }
		final int chunkX = Math.floorDiv(blockPos.getX(), TILE_SIZE);
		final int y = mapType == MapType.DYNAMIC ? blockPos.getY() : 0;
		final int chunkZ = Math.floorDiv(blockPos.getZ(), TILE_SIZE);
		final MapTileResource mapTileResource = get(new BlockPos(chunkX, y, chunkZ).asLong(), cacheDirectory -> new MapTileResource(
			world, mapType,
			chunkX, y, chunkZ,
			cacheDirectory.resolve(String.format("%s_%s_%s_%s", mapType.toString().toLowerCase(Locale.ENGLISH), chunkX, y, chunkZ))
		));
//? if >= 26.4 {
		/*return mapTileResource == null ? null : mapTileResource.getTexture();
*///? } else {
		return mapTileResource == null ? null : mapTileResource.getVertexBuffer();
//? }
	}

	public enum MapType {TERRAIN, ELEVATION, SATELLITE, DYNAMIC}
}
