package org.mtr.resource;

import net.minecraft.resources.ResourceLocation;

import java.nio.charset.StandardCharsets;

@FunctionalInterface
public interface ResourceProvider {

	String get(ResourceLocation identifier);

	/**
	 * Read a resource that is not text. Must be overridden if there can be any.
	 */
	default byte[] getBytes(ResourceLocation identifier) {
		return get(identifier).getBytes(StandardCharsets.UTF_8);
	}
}
