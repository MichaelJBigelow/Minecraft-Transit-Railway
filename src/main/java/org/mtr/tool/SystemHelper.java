package org.mtr.tool;

import com.mojang.blaze3d.Blaze3D;
import java.net.URI;

import java.io.File;

/**
 * Hands links and folders over to the operating system. Minecraft moved both calls from its platform
 * enum to Blaze3D in 26.3, along with the switch to SDL.
 */
public final class SystemHelper {

	public static void openUri(String uri) {
		Blaze3D.openUri(URI.create(uri));
	}

	public static void openFile(File file) {
		Blaze3D.openPath(file.toPath());
	}
}
