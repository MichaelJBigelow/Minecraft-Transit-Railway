package org.mtr.widget;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import gg.essential.universal.UMatrixStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import org.joml.Matrix4f;
import org.jspecify.annotations.Nullable;
import org.lwjgl.opengl.GL11;
import org.mtr.core.tool.Utilities;
import org.mtr.tool.Drawing;

import java.awt.*;
import java.util.function.Consumer;

import com.mojang.blaze3d.ProjectionType;

import gg.essential.universal.render.UGpuTextureView;
import org.mtr.render.GuiBufferSource;
import org.mtr.render.PreviewTarget;

public final class PreviewBoxComponent extends SlotBackgroundComponent {

	@Nullable
	private Double panClickX;
	@Nullable
	private Double panClickY;
	private double panX;
	private double panY;

	@Nullable
	private Float rotationClickX;
	@Nullable
	private Float rotationClickY;
	private float rotationY = getPlayerPitch();
	private float rotationX = getPlayerYaw();

	private float zoom = 1;

	@Nullable
	private PreviewTarget previewTarget;

	private final Consumer<PoseStack> onDraw;

	private static final int PAN_MULTIPLIER = 32;
	private static final int ROTATION_MULTIPLIER = 1;

	public PreviewBoxComponent(boolean allowPan, boolean allowRotation, boolean allowZoom, Consumer<PoseStack> onDraw) {
		setBackgroundColor(Color.BLACK);
		this.onDraw = onDraw;

		onMouseClickConsumer(clickEvent -> {
			if (allowPan && (clickEvent.getMouseButton() == 1 || !allowRotation)) {
				panClickX = panX - clickEvent.getRelativeX() / PAN_MULTIPLIER;
				panClickY = panY - clickEvent.getRelativeY() / PAN_MULTIPLIER;
			}

			if (allowRotation && (clickEvent.getMouseButton() == 0 || !allowPan)) {
				rotationClickX = rotationX - clickEvent.getRelativeX() / ROTATION_MULTIPLIER;
				rotationClickY = rotationY - clickEvent.getRelativeY() / ROTATION_MULTIPLIER;
			}
		});

		onMouseDragConsumer((x, y, mouseButton) -> {
			if (panClickX != null && panClickY != null) {
				panX = x / PAN_MULTIPLIER + panClickX;
				panY = y / PAN_MULTIPLIER + panClickY;
			}

			if (rotationClickX != null && rotationClickY != null) {
				rotationX = x / ROTATION_MULTIPLIER + rotationClickX;
				rotationY = Utilities.clampSafe(y / ROTATION_MULTIPLIER + rotationClickY, -90, 90);
			}
		});

		onMouseReleaseRunnable(() -> {
			panClickX = null;
			panClickY = null;
			rotationClickX = null;
			rotationClickY = null;
		});

		onMouseScrollConsumer(mouseScrollEvent -> {
			if (allowZoom) {
				zoom += (float) mouseScrollEvent.getDelta();
			}
		});
	}

	@Override
	public void extractComponent(gg.essential.elementa.renderer.ElementaExtractor extractor) {
		final UMatrixStack matrixStack = org.mtr.render.GuiBufferSource.begin(extractor);
		super.extractComponent(extractor);
		final double scaleFactor = Minecraft.getInstance().getWindow().getGuiScale();
		final int width = (int) Math.round((getWidth() - 2) * scaleFactor);
		final int height = (int) Math.round((getHeight() - 2) * scaleFactor);
		if (width > 0 && height > 0) {
			// The camera sits at the origin here, without the depth offset that the interface has elsewhere
			previewTarget = PreviewTarget.resize(previewTarget, width, height);
			final UGpuTextureView textureView = previewTarget.draw(createMatrixStack(zoom - 10), onDraw);
			GuiBufferSource.draw(textureView, GuiBufferSource.NEAREST_SAMPLER, vertexConsumer -> drawTexturedQuad(matrixStack, vertexConsumer, getLeft() + 1, getTop() + 1, getRight() - 1, getBottom() - 1, 0, 1, 1, 0));
		}
	}

	public void updateFrom(PreviewBoxComponent previewBoxComponent) {
		panX = previewBoxComponent.panX;
		panY = previewBoxComponent.panY;
		rotationY = previewBoxComponent.rotationY;
		rotationX = previewBoxComponent.rotationX;
		zoom = previewBoxComponent.zoom;
	}

	private PoseStack createMatrixStack(double z) {
		final PoseStack matrixStack = new PoseStack();
		matrixStack.translate(panX, -panY, z);
		Drawing.rotateXDegrees(matrixStack, rotationY);
		Drawing.rotateYDegrees(matrixStack, rotationX);
		return matrixStack;
	}

	private static float getPlayerYaw() {
		final LocalPlayer clientPlayerEntity = Minecraft.getInstance().player;
		return clientPlayerEntity == null ? 0 : clientPlayerEntity.getYRot() + 180;
	}

	private static float getPlayerPitch() {
		final LocalPlayer clientPlayerEntity = Minecraft.getInstance().player;
		return clientPlayerEntity == null ? 0 : clientPlayerEntity.getXRot();
	}
}
