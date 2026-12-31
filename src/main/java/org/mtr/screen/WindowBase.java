package org.mtr.screen;

import gg.essential.elementa.ElementaVersion;
import gg.essential.elementa.WindowScreen;
import gg.essential.universal.UKeyboard;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import org.jspecify.annotations.Nullable;
import org.mtr.render.GuiBufferSource;

public abstract class WindowBase extends WindowScreen {

	private boolean closeScreen = false;

	@Nullable
	private final Screen previousScreen;

	public WindowBase(@Nullable Screen previousScreen) {
		super(ElementaVersion.V11);
		this.previousScreen = previousScreen;
	}

	public WindowBase() {
		this(null);
	}

	@Override
	public void onKeyPressed(int keyCode, char typedChar, UKeyboard.@Nullable Modifiers modifiers) {
		if (keyCode != UKeyboard.KEY_ESCAPE) {
			super.onKeyPressed(keyCode, typedChar, modifiers);
		}
	}

	@Override
	public void onKeyReleased(int keyCode, char typedChar, UKeyboard.@Nullable Modifiers modifiers) {
		if (keyCode == UKeyboard.KEY_ESCAPE) {
			closeScreen = true;
		} else {
			super.onKeyReleased(keyCode, typedChar, modifiers);
		}
	}

	@Override
	public RenderState uExtractRenderState(int mouseX, int mouseY, float partialTicks) {
		try {
			return super.uExtractRenderState(mouseX, mouseY, partialTicks);
		} finally {
			GuiBufferSource.end();
		}
	}

	@Override
	public void onTick() {
		super.onTick();
		if (closeScreen) {
			Minecraft.getInstance().gui.setScreen(previousScreen);
		}
	}

	@Override
	public final boolean isPauseScreen() {
		return false;
	}

	public final void markScreenForClose() {
		closeScreen = true;
	}
}
