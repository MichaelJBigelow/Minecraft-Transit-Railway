package org.mtr.test;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.mtr.tool.DataHelper;

/**
 * Names made only of separators used to crash every client that displayed them.
 */
public final class DataHelperTest {

	@Test
	public void splitNeverReturnsAnEmptyArray() {
		for (final String text : new String[]{"", "|", "||", "|||", "||||"}) {
			Assertions.assertArrayEquals(new String[]{""}, DataHelper.splitLanguages(text), text);
			Assertions.assertTrue(DataHelper.splitNameAndSuffix(text).length > 0, text);
			Assertions.assertTrue(DataHelper.isBlankName(text), text);
			Assertions.assertEquals("", DataHelper.emptyIfBlankName(text), text);
			Assertions.assertTrue(DataHelper.formatName(text).isBlank(), text);
		}
	}

	@Test
	public void normalNamesAreSplitAsBefore() {
		Assertions.assertArrayEquals(new String[]{"a", "b"}, DataHelper.splitLanguages("a|b"));
		Assertions.assertArrayEquals(new String[]{"", "a"}, DataHelper.splitLanguages("|a|"));
		Assertions.assertArrayEquals(new String[]{"a|b", "c"}, DataHelper.splitNameAndSuffix("a|b||c"));
		Assertions.assertEquals("a b", DataHelper.formatName("a|b||c"));
		Assertions.assertEquals("a|", DataHelper.emptyIfBlankName("a|"));
		Assertions.assertFalse(DataHelper.isBlankName(" "));
	}
}
