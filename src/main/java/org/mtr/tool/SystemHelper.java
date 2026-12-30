package org.mtr.tool;

//? if >= 26.4 {
/*import com.mojang.blaze3d.Blaze3D;
import java.net.URI;
*///? } else {
import net.minecraft.Util;
//? }

import java.io.File;

/**
 * Hands links and folders over to the operating system. Minecraft moved both calls from its platform
 * enum to Blaze3D in 26.3, along with the switch to SDL.
 */
public final class SystemHelper {

	public static void openUri(String uri) {
//? if >= 26.4 {
		/*Blaze3D.openUri(URI.create(uri));
*///? } else {
		Util.getPlatform().openUri(uri);
//? }
	}

	public static void openFile(File file) {
//? if >= 26.4 {
		/*Blaze3D.openPath(file.toPath());
*///? } else {
		Util.getPlatform().openFile(file);
//? }
	}
}
