package org.mtr.screen;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.input.MouseButtonEvent;
import org.mtr.data.IGui;
import org.mtr.generated.lang.TranslationProvider;

public class FakePauseScreen extends ScreenBase implements IGui {

	private long textCooldown;
	private final String dismissPauseScreenText = TranslationProvider.GUI_MTR_DISMISS_PAUSE_SCREEN.getString();
	private final int textWidth = font.width(dismissPauseScreenText);

	@Override
	public void extractRenderState(GuiGraphicsExtractor context) {
		final int mouseX = context.mouseX();
		final int mouseY = context.mouseY();
		if (System.currentTimeMillis() < textCooldown) {
			context.pose().pushMatrix();
			final float newWidth = textWidth + TEXT_PADDING * 2F;
			final float newHeight = TEXT_HEIGHT + TEXT_PADDING * 2F;
			context.pose().translate(width / 2F - newWidth / 2F, height / 2F - newHeight / 2F);
			context.pose().scale(newWidth / width, newHeight / height);
			// Just the backdrop, because what is behind the screen can only be blurred once
			extractMenuBackground(context);
			context.pose().popMatrix();
			context.centeredText(Minecraft.getInstance().font, dismissPauseScreenText, width / 2, height / 2 - TEXT_HEIGHT / 2, ARGB_WHITE);
		}
		super.extractRenderState(context);
	}

	// The handlers take the event itself now. It is unpacked here so the body below reads the same
	// on both versions.
	@Override
	public boolean mouseClicked(MouseButtonEvent mouseButtonEvent, boolean doubleClick) {
		final double mouseX = mouseButtonEvent.x();
		final double mouseY = mouseButtonEvent.y();
		final int button = mouseButtonEvent.button();
		Minecraft.getInstance().gui.setScreen(null);
		return super.mouseClicked(mouseButtonEvent, doubleClick);
	}

	@Override
	public void mouseMoved(double mouseX, double mouseY) {
		textCooldown = System.currentTimeMillis() + 1000;
	}
}
