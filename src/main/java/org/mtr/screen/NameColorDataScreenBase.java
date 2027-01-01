package org.mtr.screen;

import gg.essential.elementa.components.ScrollComponent;
import gg.essential.elementa.components.UIWrappedText;
import gg.essential.elementa.constraints.*;
import gg.essential.universal.utils.ReleasedDynamicTexture;
import org.jspecify.annotations.Nullable;
import org.mtr.client.MinecraftClientData;
import org.mtr.core.data.NameColorDataBase;
import org.mtr.core.operation.UpdateDataRequest;
import org.mtr.core.serializer.JsonReader;
import org.mtr.core.tool.Utilities;
import org.mtr.generated.lang.TranslationProvider;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.ObjectImmutableList;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.ObjectObjectImmutablePair;
import org.mtr.packet.PacketUpdateData;
import org.mtr.registry.RegistryClient;
import org.mtr.tool.DataHelper;
import org.mtr.tool.GuiHelper;
import org.mtr.widget.BackgroundComponent;
import org.mtr.widget.ColorInputComponent;
import org.mtr.widget.ScrollPanelComponent;
import org.mtr.widget.TextInputComponent;

import java.awt.*;
import java.util.function.Function;

public abstract class NameColorDataScreenBase<T extends NameColorDataBase> extends WindowBase {

	protected final T data;

	protected final BackgroundComponent backgroundComponent;
	protected final ScrollComponent firstTabScrollComponent;

	private final Function<String, String> nameLabelFormatter;

	private final UIWrappedText titleText;
	private final TextInputComponent nameTextInput;
	@Nullable
	private final ColorInputComponent colorInputComponent;
	/**
	 * What would have been saved if nothing had been changed since the screen was opened (or since the last save)
	 */
	@Nullable
	private String savedData;

	public NameColorDataScreenBase(
		T data,
		ObjectImmutableList<ObjectObjectImmutablePair<ReleasedDynamicTexture, String>> tabs,
		TranslationProvider.TranslationHolder nameLabel,
		Function<String, String> nameLabelFormatter,
		TranslationProvider.@Nullable TranslationHolder colorLabel,
		@Nullable WindowBase previousScreen
	) {
		super(previousScreen);
		this.data = data;
		this.nameLabelFormatter = nameLabelFormatter;

		backgroundComponent = new BackgroundComponent(getWindow(), tabs);

		titleText = (UIWrappedText) new UIWrappedText("", false)
			.setChildOf(backgroundComponent.containers[0])
			.setWidth(new RelativeConstraint())
			.setColor(new Color(GuiHelper.MINECRAFT_GUI_TITLE_TEXT_COLOR));

		firstTabScrollComponent = ((ScrollPanelComponent) new ScrollPanelComponent(true)
			.setChildOf(backgroundComponent.containers[0])
			.setY(new SiblingConstraint(GuiHelper.DEFAULT_PADDING))
			.setWidth(new RelativeConstraint())
			.setHeight(new SubtractiveConstraint(new FillConstraint(), new PixelConstraint(GuiHelper.DEFAULT_PADDING)))).contentContainer;

		GuiHelper.createLabel(firstTabScrollComponent, nameLabel.getString());

		nameTextInput = (TextInputComponent) new TextInputComponent()
			.setChildOf(firstTabScrollComponent)
			.setY(new SiblingConstraint())
			.setWidth(new RelativeConstraint())
			.setHeight(new PixelConstraint(20));

		nameTextInput.setText(data.getName());
		nameTextInput.onChange(this::updateTitle);
		updateTitle();

		GuiHelper.createSpacing(firstTabScrollComponent);

		if (colorLabel == null) {
			colorInputComponent = null;
		} else {
			new UIWrappedText(colorLabel.getString(), false)
				.setChildOf(backgroundComponent.containers[1])
				.setWidth(new RelativeConstraint())
				.setColor(new Color(GuiHelper.MINECRAFT_GUI_TITLE_TEXT_COLOR));

			colorInputComponent = (ColorInputComponent) new ColorInputComponent()
				.setChildOf(backgroundComponent.containers[1])
				.setWidth(new RelativeConstraint())
				.setHeight(new RelativeConstraint());

			colorInputComponent.setSelectedColor(new Color(data.getColor()));
		}
	}

	@Override
	public final void initScreen(int width, int height) {
		// This runs again when coming back from another screen or when the window is resized
		if (savedData == null) {
			savedData = getNewData();
		}
		super.initScreen(width, height);
	}

	/**
	 * This also runs when another screen opens on top.
	 */
	@Override
	public void onScreenClose() {
		save();
		super.onScreenClose();
	}

	/**
	 * Sends the data to the server, but only if there is something to save. Otherwise, just looking at something could undo what another player has done to it in the meantime.
	 */
	protected final void save() {
		if (!MinecraftClientData.getDashboardInstance().contains(data)) {
			// Another player has deleted it, and saving it would bring it back
			return;
		}

		final String newData = getNewData();
		if (!newData.equals(savedData)) {
			savedData = newData;
			writeInputs(data);
			RegistryClient.sendPacketToServer(new PacketUpdateData(addToRequest(new UpdateDataRequest(MinecraftClientData.getDashboardInstance()), data)));
		}
	}

	/**
	 * Writes the values of all the inputs of the screen to the data.
	 *
	 * @param data either the data of this screen or a copy of it
	 */
	protected abstract void writeInputsToData(T data);

	protected abstract T createCopy(JsonReader jsonReader);

	protected abstract UpdateDataRequest addToRequest(UpdateDataRequest updateDataRequest, T data);

	private void writeInputs(T data) {
		data.setName(DataHelper.emptyIfBlankName(nameTextInput.getText()));
		if (colorInputComponent != null) {
			data.setColor(colorInputComponent.getSelectedColor().getRGB());
		}
		writeInputsToData(data);
	}

	/**
	 * The inputs are written to a copy, because they don't always give back exactly what was loaded (numbers may be rounded, for example). That alone shouldn't change anything.
	 */
	private String getNewData() {
		final T copy = createCopy(new JsonReader(Utilities.getJsonObjectFromData(data)));
		writeInputs(copy);
		return Utilities.getJsonObjectFromData(copy).toString();
	}

	private void updateTitle() {
		titleText.setText(nameLabelFormatter.apply(nameTextInput.getText()));
	}
}
