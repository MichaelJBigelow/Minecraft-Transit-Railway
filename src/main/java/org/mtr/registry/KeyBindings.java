package org.mtr.registry;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import org.mtr.MTR;
import org.mtr.generated.lang.TranslationProvider;
import net.minecraft.resources.Identifier;

public final class KeyBindings {

	// Categories are registered objects rather than translation keys from 26.1, so the mod
	// registers its own once and every binding shares it. It has to be declared above the static
	// block below: static initializers run in textual order, and that block calls
	// registerKeyBinding, which reads this field. Declaring it afterwards left it null at
	// registration time, so every binding got a null category and the key-bindings screen threw.
	private static final KeyMapping.Category CATEGORY = new KeyMapping.Category(Identifier.fromNamespaceAndPath(MTR.MOD_ID, "keybinding"));

	// The key codes come from Minecraft rather than from GLFW, because the game moved to SDL in 26.3
	// and numbers its keys differently since.
	static {
		RegistryClient.registerKeyCategory(CATEGORY);
		LIFT_MENU = registerKeyBinding(TranslationProvider.KEY_MTR_LIFT_MENU.key, InputConstants.KEY_Z);
		TRAIN_ACCELERATE = registerKeyBinding(TranslationProvider.KEY_MTR_TRAIN_ACCELERATE.key, InputConstants.KEY_UP);
		TRAIN_BRAKE = registerKeyBinding(TranslationProvider.KEY_MTR_TRAIN_BRAKE.key, InputConstants.KEY_DOWN);
		TRAIN_TOGGLE_DOORS = registerKeyBinding(TranslationProvider.KEY_MTR_TRAIN_TOGGLE_DOORS.key, InputConstants.KEY_LEFT);
	}

	public static final KeyMapping LIFT_MENU;
	public static final KeyMapping TRAIN_ACCELERATE;
	public static final KeyMapping TRAIN_BRAKE;
	public static final KeyMapping TRAIN_TOGGLE_DOORS;

	public static void init() {
		MTR.LOGGER.info("Registering Minecraft Transit Railway key bindings");
	}

	private static KeyMapping registerKeyBinding(String translationKey, int code) {
		final KeyMapping keyBinding = new KeyMapping(translationKey, code, CATEGORY);
		RegistryClient.registerKeyBinding(keyBinding);
		return keyBinding;
	}
}

// retrigger ci 
