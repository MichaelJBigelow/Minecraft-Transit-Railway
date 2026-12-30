package org.mtr;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import org.apache.commons.io.IOUtils;

import java.io.FilterReader;
import java.io.IOException;
import java.io.Reader;
import java.io.StringReader;
import java.util.Map;

/**
 * Rewrites a loot table into the form Minecraft 26.4 reads, on its way out of the source tree.
 *
 * <p>The tables are written the way 1.21 reads them. Since then a list of {@code conditions} became
 * a single {@code condition} and a list of {@code functions} a {@code modifier}, both name what they
 * are through {@code type}, and the block state check is called {@code match_block}. The old names
 * are not rejected. They are optional fields that go unread, so a table left as it is would load
 * without a complaint and drop every item regardless of its conditions: a door would drop once for
 * each of its halves, and a double slab only once.</p>
 *
 * <p>The work is done on the first read, as it is in {@link RecipeIngredientFilter}.</p>
 */
public final class LootTableFilter extends FilterReader {

	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();

	private Reader rewritten;

	public LootTableFilter(Reader in) {
		super(in);
	}

	@Override
	public int read() throws IOException {
		return rewritten().read();
	}

	@Override
	public int read(char[] buffer, int offset, int length) throws IOException {
		return rewritten().read(buffer, offset, length);
	}

	private Reader rewritten() throws IOException {
		if (rewritten == null) {
			rewritten = new StringReader(rewrite(IOUtils.toString(in)));
		}
		return rewritten;
	}

	static String rewrite(String json) {
		return GSON.toJson(rewrite(JsonParser.parseString(json)));
	}

	private static JsonElement rewrite(JsonElement element) {
		if (element.isJsonArray()) {
			final JsonArray rewrittenArray = new JsonArray();
			element.getAsJsonArray().forEach(child -> rewrittenArray.add(rewrite(child)));
			return rewrittenArray;
		}

		if (!element.isJsonObject()) {
			return element;
		}

		final JsonObject object = element.getAsJsonObject();
		final boolean isBlockStateCheck = object.has("condition") && object.get("condition").isJsonPrimitive() && object.get("condition").getAsString().equals("minecraft:block_state_property");
		final JsonObject rewrittenObject = new JsonObject();

		for (final Map.Entry<String, JsonElement> entry : object.entrySet()) {
			final String key = entry.getKey();
			final JsonElement value = entry.getValue();

			if (key.equals("conditions")) {
				rewrittenObject.add("condition", allOf(value.getAsJsonArray()));
			} else if (key.equals("functions")) {
				rewrittenObject.add("modifier", rewrite(value));
			} else if (value.isJsonPrimitive() && (key.equals("condition") || key.equals("function"))) {
				rewrittenObject.add("type", isBlockStateCheck ? new JsonPrimitive("minecraft:match_block") : value);
			} else if (isBlockStateCheck && key.equals("block")) {
				rewrittenObject.add("blocks", value);
			} else if (isBlockStateCheck && key.equals("properties")) {
				rewrittenObject.add("state", value);
			} else {
				rewrittenObject.add(key, rewrite(value));
			}
		}

		return rewrittenObject;
	}

	/**
	 * Every condition in the old list had to hold, so a list of several becomes one that says so.
	 */
	private static JsonElement allOf(JsonArray conditions) {
		if (conditions.size() == 1) {
			return rewrite(conditions.get(0));
		}
		final JsonObject allOf = new JsonObject();
		allOf.addProperty("type", "minecraft:all_of");
		allOf.add("terms", rewrite(conditions));
		return allOf;
	}
}
