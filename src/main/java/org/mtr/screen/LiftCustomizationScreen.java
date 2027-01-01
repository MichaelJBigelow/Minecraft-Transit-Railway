package org.mtr.screen;

import com.mojang.blaze3d.vertex.PoseStack;
import gg.essential.elementa.components.ScrollComponent;
import gg.essential.elementa.components.UIContainer;
import gg.essential.elementa.components.UIWrappedText;
import gg.essential.elementa.constraints.*;
import gg.essential.universal.UMinecraft;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import org.mtr.client.CustomResourceLoader;
import org.mtr.client.MinecraftClientData;
import org.mtr.core.data.Lift;
import org.mtr.core.operation.UpdateDataRequest;
import org.mtr.core.tool.Angle;
import org.mtr.core.tool.Utilities;
import org.mtr.generated.lang.TranslationProvider;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.ObjectImmutableList;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.ObjectObjectImmutablePair;
import org.mtr.model.LiftModel;
import org.mtr.packet.PacketUpdateData;
import org.mtr.registry.RegistryClient;
import org.mtr.render.RenderLifts;
import org.mtr.resource.LiftResource;
import org.mtr.tool.Drawing;
import org.mtr.tool.GuiHelper;
import org.mtr.tool.ReleasedDynamicTextureRegistry;
import org.mtr.widget.*;

import java.awt.*;

/**
 * Elementa lift customization panel for dimensions, offsets, style and orientation.
 */
public final class LiftCustomizationScreen extends WindowBase {

	private Direction liftDirection;
	private final Lift lift;
	/**
	 * What would have been saved if nothing had been changed since the screen was opened (or since the last save)
	 */
	private LiftSettings savedSettings;

	private final NumberInputComponent widthInputComponent;
	private final NumberInputComponent heightInputComponent;
	private final NumberInputComponent depthInputComponent;
	private final NumberInputComponent offsetXInputComponent;
	private final NumberInputComponent offsetYInputComponent;
	private final NumberInputComponent offsetZInputComponent;
	private final CheckboxComponent isDoubleSidedCheckboxComponent;

	private static final int MIN_DIMENSION = 2;
	private static final int MAX_DIMENSION = 16;
	private static final int MAX_OFFSET = 16;
	private static final int LEFT_WIDTH = 96;
	private static final double PREVIEW_SIZE = 8;
	private static final double MAX_PREVIEW_SCALE = 1.75;

	public LiftCustomizationScreen(Lift lift) {
		this.lift = lift;
		liftDirection = Direction.fromYRot(lift.getAngle().angleDegrees);

		final BackgroundComponent backgroundComponent = new BackgroundComponent(getWindow(), ObjectImmutableList.of(
			new ObjectObjectImmutablePair<>(ReleasedDynamicTextureRegistry.BRUSH_TEXTURE.get(), TranslationProvider.GUI_MTR_LIFT_CUSTOMIZATION.getString())
		));
		final UIContainer leftContainer = (UIContainer) new UIContainer()
			.setChildOf(backgroundComponent.containers[0])
			.setWidth(new CoerceAtMostConstraint(new RelativeConstraint(0.5F), new PixelConstraint(LEFT_WIDTH)))
			.setHeight(new RelativeConstraint());

		new UIWrappedText(TranslationProvider.GUI_MTR_LIFT_CUSTOMIZATION.getString(), false)
			.setChildOf(leftContainer)
			.setWidth(new RelativeConstraint())
			.setColor(new Color(GuiHelper.MINECRAFT_GUI_TITLE_TEXT_COLOR));

		final ScrollComponent scrollComponent = ((ScrollPanelComponent) new ScrollPanelComponent(true)
			.setChildOf(leftContainer)
			.setY(new SiblingConstraint(GuiHelper.DEFAULT_PADDING))
			.setWidth(new RelativeConstraint())
			.setHeight(new SubtractiveConstraint(new FillConstraint(), new PixelConstraint(GuiHelper.DEFAULT_PADDING)))).contentContainer;

		new PreviewBoxComponent(true, true, true, this::onDrawPreview)
			.setChildOf(backgroundComponent.containers[0])
			.setX(new SiblingConstraint(GuiHelper.DEFAULT_PADDING))
			.setWidth(new SubtractiveConstraint(new FillConstraint(), new PixelConstraint(GuiHelper.DEFAULT_PADDING)))
			.setHeight(new RelativeConstraint());

		GuiHelper.createLabel(scrollComponent, TranslationProvider.GUI_MTR_DIMENSIONS.getString());
		widthInputComponent = createNumberInput(scrollComponent, "X", lift.getWidth(), MIN_DIMENSION, MAX_DIMENSION);
		heightInputComponent = createNumberInput(scrollComponent, "Y", lift.getHeight(), MIN_DIMENSION, MAX_DIMENSION);
		depthInputComponent = createNumberInput(scrollComponent, "Z", lift.getDepth(), MIN_DIMENSION, MAX_DIMENSION);

		GuiHelper.createSpacing(scrollComponent);
		GuiHelper.createLabel(scrollComponent, TranslationProvider.GUI_MTR_OFFSET.getString());
		offsetXInputComponent = createNumberInput(scrollComponent, "X", lift.getOffsetX(), -MAX_OFFSET, MAX_OFFSET);
		offsetYInputComponent = createNumberInput(scrollComponent, "Y", lift.getOffsetY(), -MAX_OFFSET, MAX_OFFSET);
		offsetZInputComponent = createNumberInput(scrollComponent, "Z", lift.getOffsetZ(), -MAX_OFFSET, MAX_OFFSET);

		GuiHelper.createSpacing(scrollComponent);
		isDoubleSidedCheckboxComponent = (CheckboxComponent) new CheckboxComponent()
			.setChildOf(scrollComponent)
			.setY(new SiblingConstraint(GuiHelper.DEFAULT_PADDING))
			.setWidth(new RelativeConstraint());

		isDoubleSidedCheckboxComponent.setChecked(lift.getIsDoubleSided());
		isDoubleSidedCheckboxComponent.setText(TranslationProvider.GUI_MTR_LIFT_IS_DOUBLE_SIDED.getString());
		isDoubleSidedCheckboxComponent.onClick(() -> lift.setIsDoubleSided(isDoubleSidedCheckboxComponent.isChecked()));

		GuiHelper.createSpacing(scrollComponent);
		GuiHelper.createLabel(scrollComponent, TranslationProvider.GUI_MTR_STYLES.getString());
		final ButtonComponent editStylesButtonComponent = (ButtonComponent) new ButtonComponent(true)
			.setChildOf(scrollComponent)
			.setY(new SiblingConstraint())
			.setWidth(new RelativeConstraint());

		editStylesButtonComponent.setText(Component.translatable("selectWorld.edit").getString());
		editStylesButtonComponent.onClick(() -> UMinecraft.setCurrentScreenObj(createLiftStyleSelectorScreen()));

		final ButtonComponent rotateAnticlockwiseButton = (ButtonComponent) new ButtonComponent(true)
			.setChildOf(scrollComponent)
			.setY(new SiblingConstraint())
			.setWidth(new RelativeConstraint());

		rotateAnticlockwiseButton.setText(TranslationProvider.GUI_MTR_ROTATE_ANTICLOCKWISE.getString());
		rotateAnticlockwiseButton.onClick(() -> {
			liftDirection = liftDirection.getCounterClockWise();
			lift.setAngle(Angle.fromAngle(liftDirection.toYRot()));
		});

		final ButtonComponent rotateClockwiseButton = (ButtonComponent) new ButtonComponent(true)
			.setChildOf(scrollComponent)
			.setY(new SiblingConstraint())
			.setWidth(new RelativeConstraint());

		rotateClockwiseButton.setText(TranslationProvider.GUI_MTR_ROTATE_CLOCKWISE.getString());
		rotateClockwiseButton.onClick(() -> {
			liftDirection = liftDirection.getClockWise();
			lift.setAngle(Angle.fromAngle(liftDirection.toYRot()));
		});

		savedSettings = getSettings();
	}

	/**
	 * Sends the lift to the server, but only if there is something to save. Otherwise, just looking at it could undo what another player has done to it in the meantime.
	 * This also runs when the style selector opens on top.
	 */
	@Override
	public void onScreenClose() {
		final LiftSettings newSettings = getSettings();
		// The lift may have been replaced by a newer version or deleted since the screen was opened
		final Lift newLift = MinecraftClientData.getLift(lift.getId());

		if (newLift != null && !newSettings.equals(savedSettings)) {
			savedSettings = newSettings;
			newSettings.write(lift);
			newSettings.write(newLift);
			RegistryClient.sendPacketToServer(new PacketUpdateData(new UpdateDataRequest(MinecraftClientData.getInstance()).addLift(newLift)));
		}

		super.onScreenClose();
	}

	private LiftSettings getSettings() {
		return new LiftSettings(
			getDimension(heightInputComponent),
			getDimension(widthInputComponent),
			getDimension(depthInputComponent),
			Utilities.clampSafe(offsetXInputComponent.getValue(), -MAX_OFFSET, MAX_OFFSET),
			Utilities.clampSafe(offsetYInputComponent.getValue(), -MAX_OFFSET, MAX_OFFSET),
			Utilities.clampSafe(offsetZInputComponent.getValue(), -MAX_OFFSET, MAX_OFFSET),
			isDoubleSidedCheckboxComponent.isChecked(),
			lift.getStyle(),
			lift.getAngle()
		);
	}

	/**
	 * @return the size in steps of half a block, because the lift models only exist in those sizes
	 */
	private static double getDimension(NumberInputComponent numberInputComponent) {
		return Utilities.clampSafe(Math.round(numberInputComponent.getValue() * 2) / 2D, MIN_DIMENSION, MAX_DIMENSION);
	}

	private void onDrawPreview(PoseStack matrixStack) {
		// The numbers are only written to the lift when closing, so take them from the inputs
		final double height = Utilities.clampSafe(heightInputComponent.getValue(), MIN_DIMENSION, MAX_DIMENSION);
		final double width = Utilities.clampSafe(widthInputComponent.getValue(), MIN_DIMENSION, MAX_DIMENSION);
		final double depth = Utilities.clampSafe(depthInputComponent.getValue(), MIN_DIMENSION, MAX_DIMENSION);
		// Large lifts are made smaller to fit, and small ones a little bigger
		final float scale = (float) Math.min(MAX_PREVIEW_SCALE, PREVIEW_SIZE / Math.sqrt(height * height + width * width + depth * depth));

		matrixStack.pushPose();
		matrixStack.scale(scale, scale, scale);
		// The same way around as in the world
		Drawing.rotateYRadians(matrixStack, (float) (Math.PI / 2 - lift.getAngle().angleRadians));
		matrixStack.translate(0, -height / 2, 0);
		LiftModel.get(height, width, depth, isDoubleSidedCheckboxComponent.isChecked(), RenderLifts.getLiftResource(lift.getStyle()).getTexture()).renderPreview(matrixStack);
		matrixStack.popPose();
	}

	private LiftStyleSelectorScreen createLiftStyleSelectorScreen() {
		final ObjectImmutableList<LiftResource> allLiftResources = CustomResourceLoader.getLifts();
		final LiftStyleSelectorScreen liftStyleSelectorScreen = new LiftStyleSelectorScreen(liftStyles -> lift.setStyle(liftStyles.isEmpty() ? allLiftResources.getFirst().getId() : liftStyles.getFirst().getId()), this);
		liftStyleSelectorScreen.setAvailableList(allLiftResources);

		allLiftResources.forEach(liftResource -> {
			if (liftResource.getId().equals(lift.getStyle())) {
				liftStyleSelectorScreen.selectData(liftResource);
			}
		});

		return liftStyleSelectorScreen;
	}

	private static NumberInputComponent createNumberInput(UIContainer container, String axis, double value, int min, int max) {
		final NumberInputComponent numberInputComponent = (NumberInputComponent) new NumberInputComponent(min, max, 0.5, true, null)
			.setChildOf(container)
			.setY(new SiblingConstraint())
			.setWidth(new RelativeConstraint());

		numberInputComponent.setPrefix(axis + " ");
		numberInputComponent.setValue(value);
		return numberInputComponent;
	}

	private record LiftSettings(double height, double width, double depth, double offsetX, double offsetY, double offsetZ, boolean isDoubleSided, String style, Angle angle) {

		private void write(Lift lift) {
			lift.setDimensions(height, width, depth, offsetX, offsetY, offsetZ);
			lift.setIsDoubleSided(isDoubleSided);
			lift.setStyle(style);
			lift.setAngle(angle);
		}
	}
}
