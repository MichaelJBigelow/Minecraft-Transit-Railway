package org.mtr.registry;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import org.mtr.MTR;
import org.mtr.generated.lang.TranslationProvider;
//? if >= 26.1 {
/*import net.minecraft.resources.ResourceLocation;
import org.mtr.MTR;
*///? }

public final class KeyBindings {

//? if >= 26.1 {
	/*// Categories are registered objects rather than translation keys from 26.1, so the mod
	// registers its own once and every binding shares it. It has to be declared above the static
	// block below: static initializers run in textual order, and that block calls
	// registerKeyBinding, which reads this field. Declaring it afterwards left it null at
	// registration time, so every binding got a null category and the key-bindings screen threw.
	private static final KeyMapping.Category CATEGORY = KeyMapping.Category.register(ResourceLocation.fromNamespaceAndPath(MTR.MOD_ID, "keybinding"));
*///? }

	// The key codes come from Minecraft rather than from GLFW, because the game moved to SDL in 26.3
	// and numbers its keys differently since.
	static {
		LIFT_MENU = registerKeyBinding(TranslationProvider.KEY_MTR_LIFT_MENU.key, InputConstants.KEY_Z, TranslationProvider.CATEGORY_MTR_KEYBINDING.key);
		TRAIN_ACCELERATE = registerKeyBinding(TranslationProvider.KEY_MTR_TRAIN_ACCELERATE.key, InputConstants.KEY_UP, TranslationProvider.CATEGORY_MTR_KEYBINDING.key);
		TRAIN_BRAKE = registerKeyBinding(TranslationProvider.KEY_MTR_TRAIN_BRAKE.key, InputConstants.KEY_DOWN, TranslationProvider.CATEGORY_MTR_KEYBINDING.key);
		TRAIN_TOGGLE_DOORS = registerKeyBinding(TranslationProvider.KEY_MTR_TRAIN_TOGGLE_DOORS.key, InputConstants.KEY_LEFT, TranslationProvider.CATEGORY_MTR_KEYBINDING.key);
	}

	public static final KeyMapping LIFT_MENU;
	public static final KeyMapping TRAIN_ACCELERATE;
	public static final KeyMapping TRAIN_BRAKE;
	public static final KeyMapping TRAIN_TOGGLE_DOORS;

	public static void init() {
		MTR.LOGGER.info("Registering Minecraft Transit Railway key bindings");
	}

//? if >= 26.1 {
	/*// The category argument is kept so that the callers read the same on both versions, but it is
	// the CATEGORY field above that names the category from 26.1.
	private static KeyMapping registerKeyBinding(String translationKey, int code, String category) {
		final KeyMapping keyBinding = new KeyMapping(translationKey, code, CATEGORY);
*///? } else {
	private static KeyMapping registerKeyBinding(String translationKey, int code, String category) {
		final KeyMapping keyBinding = new KeyMapping(translationKey, code, category);
//? }
		RegistryClient.registerKeyBinding(keyBinding);
		return keyBinding;
	}
}

// retrigger ci 
