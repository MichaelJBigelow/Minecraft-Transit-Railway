package org.mtr.data;

import lombok.Getter;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.saveddata.SavedData;
import org.mtr.MTR;
import org.mtr.libraries.it.unimi.dsi.fastutil.longs.LongAVLTreeSet;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.saveddata.SavedDataType;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.level.storage.SavedDataStorage;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.stream.LongStream;

/**
 * This class is for storing extra world data that is not stored in Transport Simulation Core.
 * For example, "Disable Next Station Announcements" is a Minecraft-only setting which isn't tracked by Transport Simulation Core.
 */
public final class PersistentStateData extends SavedData {

	@Getter
	private final String uniqueWorldId;
	private final LongAVLTreeSet routeIdsWithDisabledAnnouncements = new LongAVLTreeSet();

	private static final String KEY_UNIQUE_WORLD_ID = "unique_world_id";
	private static final String KEY_ROUTE_IDS_WITH_DISABLED_ANNOUNCEMENTS = "route_ids_with_disabled_announcements";

	// Saved data is described by a codec from 26.1 rather than by a pair of read and write methods.
	//
	// The route identifiers go through LONG_STREAM rather than a list of longs, because that is what
	// writes a long array tag, which is the shape putLongArray wrote and therefore the shape already
	// on disk. A list of longs compiles just as well and reads back as a list of separate tags, which
	// would silently find nothing in an existing world.
	//
	// Only the contents are the same as before. The file itself is in a new place, see getLegacyFile.
	//
	// The array is carried rather than the stream itself: a stream can only be read once, and the
	// getter is not promised to be called only once.
	private static final Codec<long[]> ROUTE_IDS_CODEC = Codec.LONG_STREAM.xmap(LongStream::toArray, LongStream::of);

	public static final SavedDataType<PersistentStateData> SAVED_DATA_TYPE = new SavedDataType<>(
		Identifier.fromNamespaceAndPath(MTR.MOD_ID, MTR.MOD_ID),
		PersistentStateData::new,
		RecordCodecBuilder.create(instance -> instance.group(
			Codec.STRING.optionalFieldOf(KEY_UNIQUE_WORLD_ID, "").forGetter(persistentStateData -> persistentStateData.uniqueWorldId),
			ROUTE_IDS_CODEC.optionalFieldOf(KEY_ROUTE_IDS_WITH_DISABLED_ANNOUNCEMENTS, new long[0]).forGetter(persistentStateData -> persistentStateData.routeIdsWithDisabledAnnouncements.toLongArray())
		).apply(instance, PersistentStateData::new)),
		DataFixTypes.LEVEL
	);

	public PersistentStateData() {
		super();
		uniqueWorldId = MTR.randomString();
	}

	private PersistentStateData(String savedUniqueWorldId, long[] savedRouteIdsWithDisabledAnnouncements) {
		super();
		if (savedUniqueWorldId.isEmpty()) {
			uniqueWorldId = MTR.randomString();
			setDirty();
		} else {
			uniqueWorldId = savedUniqueWorldId;
		}
		for (final long routeId : savedRouteIdsWithDisabledAnnouncements) {
			routeIdsWithDisabledAnnouncements.add(routeId);
		}
	}

	/**
	 * Sits here rather than at each of the three packets that ask for it, so that the difference
	 * between describing this data by a factory and describing it by a type is written once.
	 */
	public static PersistentStateData get(ServerLevel serverLevel) {
		final SavedDataStorage savedDataStorage = serverLevel.getDataStorage();
		final PersistentStateData persistentStateData = savedDataStorage.get(SAVED_DATA_TYPE);
		if (persistentStateData == null) {
			final PersistentStateData newPersistentStateData = readLegacyFile(getLegacyFile(serverLevel.getServer().getWorldPath(LevelResource.ROOT), serverLevel.dimension()));
			savedDataStorage.set(SAVED_DATA_TYPE, newPersistentStateData);
			return newPersistentStateData;
		} else {
			return persistentStateData;
		}
	}

	/**
	 * Before Minecraft 26.1, the data of each dimension was in a different folder and mods could not choose a subfolder.
	 * The game moves its own files when it upgrades a world, but leaves the files of mods where they were.
	 */
	public static Path getLegacyFile(Path worldDirectory, ResourceKey<Level> dimension) {
		final Path dimensionDirectory;
		if (dimension.equals(Level.OVERWORLD)) {
			dimensionDirectory = worldDirectory;
		} else if (dimension.equals(Level.NETHER)) {
			dimensionDirectory = worldDirectory.resolve("DIM-1");
		} else if (dimension.equals(Level.END)) {
			dimensionDirectory = worldDirectory.resolve("DIM1");
		} else {
			dimensionDirectory = DimensionType.getStorageFolder(dimension, worldDirectory);
		}
		return dimensionDirectory.resolve("data").resolve(MTR.MOD_ID + ".dat");
	}

	/**
	 * @return the data from an older version of Minecraft or new data if there is none
	 */
	public static PersistentStateData readLegacyFile(Path legacyFile) {
		if (Files.exists(legacyFile)) {
			try {
				final CompoundTag data = NbtIo.readCompressed(legacyFile, NbtAccounter.unlimitedHeap()).getCompoundOrEmpty("data");
				final PersistentStateData persistentStateData = new PersistentStateData(data.getStringOr(KEY_UNIQUE_WORLD_ID, ""), data.getLongArray(KEY_ROUTE_IDS_WITH_DISABLED_ANNOUNCEMENTS).orElse(new long[0]));
				MTR.LOGGER.info("Imported data from an older version of Minecraft from [{}]", legacyFile);
				return persistentStateData;
			} catch (Exception e) {
				MTR.LOGGER.error("Failed to import data from an older version of Minecraft from [{}]", legacyFile, e);
			}
		}
		return new PersistentStateData();
	}

	public boolean getRouteIdHasDisabledAnnouncements(long routeId) {
		return routeIdsWithDisabledAnnouncements.contains(routeId);
	}

	public void setRouteIdHasDisabledAnnouncements(long routeId, boolean isDisabled) {
		if (isDisabled) {
			routeIdsWithDisabledAnnouncements.add(routeId);
		} else {
			routeIdsWithDisabledAnnouncements.remove(routeId);
		}
		setDirty();
	}
}
