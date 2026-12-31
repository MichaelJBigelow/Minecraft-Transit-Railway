package org.mtr.sound;

import net.minecraft.resources.Identifier;
import org.apache.commons.lang3.StringUtils;
import org.mtr.MTR;

import java.util.ArrayList;
import java.util.Locale;

public final class BveMotorData4 extends BveMotorDataBase { // 4 for BVE4 and OpenBVE

	private final Channel[] channels = new Channel[4];
	private final int soundCount;

	private static final int NO_SOUND = -1;

	public BveMotorData4(String baseName) {
		for (int i = 0; i < channels.length; ++i) {
			channels[i] = new Channel();
		}

		String textContent = BveVehicleSoundConfig.readResource(Identifier.parse(baseName + "/train.dat"));
		String[] lines = textContent.split("[\\r\\n]+");
		String section = "";
		String firstInvalidLine = null;
		int invalidLineCount = 0;
		for (final String line : lines) {
			final String lineTrim = line.trim().toLowerCase(Locale.ENGLISH);
			if (StringUtils.isEmpty(lineTrim)) {
				continue;
			}
			if (lineTrim.startsWith("#")) {
				section = lineTrim.substring(1).trim().toLowerCase(Locale.ENGLISH);
				continue;
			}
			switch (section) {
				case "motor_p1":
				case "motor_p2":
				case "motor_b1":
				case "motor_b2":
					int listIndex = (section.charAt(6) == 'p' ? 0 : 2) + (section.charAt(7) == '1' ? 0 : 1);
					String[] tokens = lineTrim.split(",");
					int soundId = NO_SOUND;
					float pitch = 0;
					float volume = 0;
					try {
						soundId = Integer.parseInt(tokens[0].trim());
						pitch = Float.parseFloat(tokens[1].trim()) / 100F;
						volume = Float.parseFloat(tokens[2].trim()) / 128F;
					} catch (Exception e) {
						// Still add an entry, because the position of a line is the speed that it is for
						soundId = NO_SOUND;
						firstInvalidLine = firstInvalidLine == null ? line : firstInvalidLine;
						invalidLineCount++;
					}
					channels[listIndex].soundIds.add(soundId);
					channels[listIndex].pitches.add(pitch);
					channels[listIndex].volumes.add(volume);
					channels[listIndex].maxSoundId = Math.max(channels[listIndex].maxSoundId, soundId);
					channels[listIndex].maxEntryId++;
					break;
			}
		}

		if (invalidLineCount > 0) {
			MTR.LOGGER.warn("Ignored {} invalid line(s) in [{}/train.dat], the first one is [{}]", invalidLineCount, baseName, firstInvalidLine);
		}

		int maxSoundId = -1;
		for (final Channel channel : channels) {
			maxSoundId = Math.max(maxSoundId, channel.maxSoundId);
		}
		soundCount = maxSoundId + 1;
	}

	@Override
	public int getSoundCount() {
		return soundCount;
	}

	@Override
	public float getPitch(int index, float speed, float power) {
		if (power == 0) {
			return 0;
		}
		int offset = power > 0 ? 0 : 2;
		int entryIndex = (int) (speed / 0.2F);
		if (index == getSafe(channels[offset].soundIds, Math.min(channels[offset].maxEntryId, entryIndex), NO_SOUND)) {
			return getSafe(channels[offset].pitches, entryIndex, 0F);
		}
		if (index == getSafe(channels[offset + 1].soundIds, Math.min(channels[offset + 1].maxEntryId, entryIndex), NO_SOUND)) {
			return getSafe(channels[offset + 1].pitches, entryIndex, 0F);
		}
		return 0;
	}

	@Override
	public float getVolume(int index, float speed, float power) {
		if (power == 0) {
			return 0;
		}
		int offset = power > 0 ? 0 : 2;
		int entryIndex = (int) (speed / 0.2F);
		if (index == getSafe(channels[offset].soundIds, Math.min(channels[offset].maxEntryId, entryIndex), NO_SOUND)) {
			return getSafe(channels[offset].volumes, entryIndex, 0F) * Math.abs(power);
		}
		if (index == getSafe(channels[offset + 1].soundIds, Math.min(channels[offset + 1].maxEntryId, entryIndex), NO_SOUND)) {
			return getSafe(channels[offset + 1].volumes, entryIndex, 0F) * Math.abs(power);
		}
		return 0;
	}

	private static <T> T getSafe(ArrayList<T> list, int index, T defaultValue) {
		return list.isEmpty() ? defaultValue : list.get(Math.clamp(index, 0, list.size() - 1));
	}

	public static class Channel {
		public final ArrayList<Integer> soundIds = new ArrayList<>();
		public final ArrayList<Float> pitches = new ArrayList<>();
		public final ArrayList<Float> volumes = new ArrayList<>();
		public int maxEntryId = -1;
		public int maxSoundId = -1;
	}
}
