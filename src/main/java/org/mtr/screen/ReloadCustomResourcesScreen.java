package org.mtr.screen;

import net.minecraft.client.Minecraft;
import org.mtr.MTR;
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
			runTask();
		} else if (i < 0) {
			Minecraft.getInstance().gui.setScreen(null);
		} else {
			i++;
		}
	}

	@Override
	public void removed() {
		super.removed();
		// If the screen is closed early, still run the task because something could be waiting for it.
		// Schedule it because the task can open a screen, which must not happen while the game is changing screens.
		Minecraft.getInstance().schedule(this::runTask);
	}

	private void runTask() {
		if (i >= 0) {
			i = -1;
			try {
				task.run();
			} catch (Exception e) {
				// An exception while drawing a screen would crash the game
				MTR.LOGGER.error("Failed to reload custom resources", e);
			}
		}
	}
}
