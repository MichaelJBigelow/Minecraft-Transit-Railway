package org.mtr.tool;

import org.mtr.cache.GenericStringCache;
import org.mtr.core.data.NameColorDataBase;
import org.mtr.generated.lang.TranslationProvider;

/**
 * String and data transformation utilities for UI display.
 * Handles name fallbacks (untitled placeholders), station exit name parsing with caching.
 */
public final class DataHelper {

	private static final GenericStringCache<String[]> STATION_EXIT_NAME_SPLIT_CACHE = new GenericStringCache<>(30000, false);

	/**
	 * Splits text at each {@code |}, which separates languages or lines.
	 * Unlike {@link String#split(String)}, which returns an empty array for text made only of separators, the result always has at least one element.
	 */
	public static String[] splitLanguages(String text) {
		return splitNeverEmpty(text, "\\|");
	}

	/**
	 * Splits a name at each {@code ||}, which separates the visible name from the suffix that tells apart routes with the same name.
	 * The result always has at least one element.
	 */
	public static String[] splitNameAndSuffix(String name) {
		return splitNeverEmpty(name, "\\|\\|");
	}

	/**
	 * Same as {@link org.mtr.core.tool.Utilities#formatName(String)}, but accepts a name made only of separators.
	 */
	public static String formatName(String name) {
		return formatNameOnly(splitNameAndSuffix(name)[0]);
	}

	/**
	 * @return whether the text has nothing to show, because it is empty or made only of separators
	 */
	public static boolean isBlankName(String text) {
		return text.chars().allMatch(c -> c == '|');
	}

	/**
	 * Use this before saving text that a player typed, so that text made only of separators is never stored.
	 */
	public static String emptyIfBlankName(String text) {
		return isBlankName(text) ? "" : text;
	}

	public static String formatNameOnly(String name) {
		return name.replace("|", " ");
	}

	public static String getNameOrUntitled(NameColorDataBase nameColorDataBase) {
		return getNameOrUntitled(nameColorDataBase.getName());
	}

	public static String getNameOrUntitled(String name) {
		return isBlankName(name) ? TranslationProvider.GUI_MTR_UNTITLED.getString() : name;
	}

	public static String[] getSplitStationExitName(String stationExitName) {
		return STATION_EXIT_NAME_SPLIT_CACHE.get(stationExitName, () -> splitStationExitName(stationExitName));
	}

	private static String[] splitNeverEmpty(String text, String regex) {
		final String[] textSplit = text.split(regex);
		return textSplit.length == 0 ? new String[]{""} : textSplit;
	}

	private static String[] splitStationExitName(String stationExitName) {
		final char[] chars = stationExitName.toCharArray();
		final StringBuilder firstString = new StringBuilder();
		final StringBuilder secondString = new StringBuilder();
		int firstCharType = 0;

		for (int i = 0; i < chars.length; i++) {
			final char c = chars[i];
			if (i == 0) {
				firstCharType = getCharType(c);
				firstString.append(c);
			} else {
				if (firstCharType != 0 && getCharType(c) == firstCharType) {
					firstString.append(c);
				} else {
					firstCharType = 0;
					secondString.append(c);
				}
			}
		}

		return new String[]{firstString.toString(), secondString.toString()};
	}

	private static int getCharType(char c) {
		if (Character.isDigit(c)) {
			return 1;
		} else if (Character.isEmoji(c)) {
			return 2;
		} else if (Character.isUpperCase(c)) {
			return 3;
		} else if (Character.isLowerCase(c)) {
			return 4;
		} else if (Character.isAlphabetic(c)) {
			return 5;
		} else {
			return 6;
		}
	}
}
