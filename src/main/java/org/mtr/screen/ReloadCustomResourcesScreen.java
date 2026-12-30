package org.mtr.screen;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import org.mtr.data.IGui;
import org.mtr.generated.lang.TranslationProvider;

public class ReloadCustomResourcesScreen extends ScreenBase implements IGui {

	int i = 0;

	private final Runnable task;
	private final String resourceReloadingInProgressText = TranslationProvider.GUI_MTR_RESOURCE_RELOADING_IN_PROGRESS.getString();

	public ReloadCustomResourcesScreen(Runnable task) {
		this.task = task;
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor context) {
		final int mouseX = context.mouseX();
		final int mouseY = context.mouseY();
		context.centeredText(Minecraft.getInstance().font, resourceReloadingInProgressText, width / 2, height / 2 - TEXT_HEIGHT / 2, ARGB_WHITE);
		super.extractRenderState(context);

		if (i > 10) {
			i = -1;
			task.run();
		} else if (i < 0) {
			Minecraft.getInstance().gui.setScreen(null);
		} else {
			i++;
		}
	}
}
