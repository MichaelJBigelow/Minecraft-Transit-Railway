package org.mtr.servlet;

import com.mojang.blaze3d.platform.NativeImage;
import gg.essential.universal.UMinecraft;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;
import org.mtr.MTR;
import org.mtr.client.CustomResourceLoader;
import org.mtr.core.serializer.JsonReader;
import org.mtr.core.servlet.HttpResponseStatus;
import org.mtr.core.servlet.ServletBase;
import org.mtr.core.tool.Utilities;
import org.mtr.libraries.com.google.gson.JsonObject;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.Object2ObjectAVLTreeMap;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.ObjectArrayList;
import org.mtr.libraries.jakarta.servlet.AsyncContext;
import org.mtr.libraries.jakarta.servlet.ServletException;
import org.mtr.libraries.jakarta.servlet.http.HttpServlet;
import org.mtr.libraries.jakarta.servlet.http.HttpServletRequest;
import org.mtr.libraries.jakarta.servlet.http.HttpServletResponse;
import org.mtr.resource.*;
import org.mtr.screen.ReloadCustomResourcesScreen;
import org.mtr.tool.TextureHelper;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.Path;

public abstract class AbstractResourcePackCreatorServlet extends HttpServlet {

	protected static final Object2ObjectAVLTreeMap<String, String> MODELS = new Object2ObjectAVLTreeMap<>();
	protected static final Object2ObjectAVLTreeMap<String, byte[]> MODEL_BYTES = new Object2ObjectAVLTreeMap<>();
	protected static final Object2ObjectAVLTreeMap<String, byte[]> TEXTURES = new Object2ObjectAVLTreeMap<>();
	/**
	 * The model properties and position definitions of the uploaded vehicles
	 */
	protected static final Object2ObjectAVLTreeMap<String, String> JSON_FILES = new Object2ObjectAVLTreeMap<>();

	/**
	 * Reads uploaded files first, then those in the active resource packs
	 */
	protected static final ResourceProvider RESOURCE_PROVIDER = new ResourceProvider() {
		@Override
		public String get(Identifier identifier) {
			final String modelString = MODELS.get(identifier.toString());
			final String uploadedString = modelString == null ? JSON_FILES.get(identifier.toString()) : modelString;
			return uploadedString == null ? ResourceManagerHelper.readResource(identifier) : uploadedString;
		}

		@Override
		public byte[] getBytes(Identifier identifier) {
			final byte[] modelBytes = MODEL_BYTES.get(identifier.toString());
			return modelBytes == null ? ResourceManagerHelper.readResourceBytes(identifier) : modelBytes;
		}
	};

	@Nullable
	protected static ResourceWrapper resourceWrapper;

	/**
	 * The Resource Pack Creator changes files and screens on this computer, so players connected to a world hosted here must not be able to use it.
	 * This checks a header and not the path, because a path can be written in many ways.
	 */
	@Override
	protected void service(HttpServletRequest httpServletRequest, HttpServletResponse httpServletResponse) throws ServletException, IOException {
		if (httpServletRequest.getHeader(RequestHelper.FORWARDED_HEADER) == null) {
			super.service(httpServletRequest, httpServletResponse);
		} else {
			httpServletResponse.setStatus(HttpServletResponse.SC_FORBIDDEN);
		}
	}

	protected static void returnStandardResponse(HttpServletResponse httpServletResponse, AsyncContext asyncContext, @Nullable String refreshVehicleId) {
		if (resourceWrapper == null) {
			ServletBase.sendResponse(httpServletResponse, asyncContext, String.valueOf((Object) null), "", HttpResponseStatus.OK);
		} else {
			resourceWrapper.updateMinecraftInfo();
			ServletBase.sendResponse(httpServletResponse, asyncContext, Utilities.getJsonObjectFromData(resourceWrapper).toString(), "", HttpResponseStatus.OK);
			if (refreshVehicleId != null) {
				final JsonObject vehiclesFlattened = resourceWrapper.flatten();
				final Minecraft minecraftClient = Minecraft.getInstance();
				minecraftClient.execute(() -> {
					if (refreshVehicleId.isEmpty()) {
						UMinecraft.setCurrentScreenObj(new ReloadCustomResourcesScreen(() -> refreshVehicles(refreshVehicleId, vehiclesFlattened)));
					} else {
						refreshVehicles(refreshVehicleId, vehiclesFlattened);
					}
				});
			}
		}
	}

	protected static void returnErrorResponse(HttpServletResponse httpServletResponse, AsyncContext asyncContext) {
		ServletBase.sendResponse(httpServletResponse, asyncContext, new JsonObject().toString(), "", HttpResponseStatus.BAD_REQUEST);
	}

	/**
	 * Runs a task while the game shows the reload screen. The task must send a response when it is done.
	 * If it fails, an error response is sent instead, otherwise the website would wait forever.
	 */
	protected static void runWithReloadScreen(HttpServletResponse httpServletResponse, AsyncContext asyncContext, Runnable task) {
		Minecraft.getInstance().execute(() -> UMinecraft.setCurrentScreenObj(new ReloadCustomResourcesScreen(() -> {
			try {
				task.run();
			} catch (Exception e) {
				MTR.LOGGER.error("Failed to process Resource Pack Creator request", e);
				returnErrorResponse(httpServletResponse, asyncContext);
			}
		})));
	}

	/**
	 * Reads an uploaded file. If the file is broken, it is skipped and its name is sent to the website with the next response.
	 */
	protected static void uploadResource(String name, byte[] bytes, String content) {
		try {
			readResource(name, bytes, content);
		} catch (Exception e) {
			MTR.LOGGER.error("Failed to read uploaded resource [{}]", name, e);
			if (resourceWrapper != null) {
				resourceWrapper.addFailedResource(name);
			}
		}
	}

	private static void readResource(String name, byte[] bytes, String content) throws IOException {
		if (resourceWrapper != null) {
			if (name.endsWith(".png")) {
				final Identifier identifier = Identifier.parse(name);
				final ByteBuffer byteBuffer = ByteBuffer.allocateDirect(bytes.length);
				byteBuffer.put(bytes);
				byteBuffer.rewind();
				final NativeImage nativeImage = NativeImage.read(byteBuffer);
				resourceWrapper.addTextureResource(name);
				TEXTURES.put(name, bytes);
				Minecraft.getInstance().execute(() -> {
					TextureHelper.register(identifier, nativeImage);
					MTR.LOGGER.info("Registered temporary texture [{}]", identifier.toString());
				});
			} else if (name.endsWith(".bbmodel")) {
				final String[] nameSplit = name.split("[^a-z0-9_]");
				final ObjectArrayList<String> modelParts = new ObjectArrayList<>();
				final JsonObject modelObject = Utilities.parseJson(content);
				BlockbenchModelValidator.validate(modelObject, nameSplit[Math.max(0, nameSplit.length - 2)], null);
				new BlockbenchModel(new JsonReader(modelObject)).getOutlines().forEach(blockbenchOutline -> modelParts.add(blockbenchOutline.getName()));
				resourceWrapper.addModelResource(new ModelWrapper(name, modelParts));
				MODELS.put(name, modelObject.toString());
			} else if (name.endsWith(".mqoz")) {
				resourceWrapper.addModelResource(new ModelWrapper(name, ModelResourceLoader.getModelParts(name, bytes)));
				MODEL_BYTES.put(name, bytes);
			} else if (ModelResourceLoader.isSupportedModelResource(name)) {
				resourceWrapper.addModelResource(new ModelWrapper(name, ModelResourceLoader.getModelParts(name, bytes)));
				MODELS.put(name, content);
			} else if (name.endsWith(".mtl")) {
				MODELS.put(name, content);
			}
		}
	}

	protected static Path getBackupFile() {
		return Minecraft.getInstance().gameDirectory.toPath().resolve("config/mtr-resource-pack-creator-backup.json");
	}

	protected static void setEncoding(HttpServletRequest httpServletRequest, HttpServletResponse httpServletResponse) {
		try {
			httpServletRequest.setCharacterEncoding("UTF-8");
			httpServletResponse.setCharacterEncoding("UTF-8");
		} catch (Exception e) {
			MTR.LOGGER.error("Failed to set request and response encoding", e);
		}
	}

	private static void refreshVehicles(String refreshVehicleId, JsonObject vehiclesFlattened) {
		CustomResourceLoader.clearCustomVehicles(refreshVehicleId);
		new ResourceWrapper(new JsonReader(vehiclesFlattened), new ObjectArrayList<>(), new ObjectArrayList<>()).iterateVehicles(vehicleResourceWrapper -> {
			if (refreshVehicleId.isEmpty() || vehicleResourceWrapper.getId().equals(refreshVehicleId)) {
				CustomResourceLoader.registerVehicle(vehicleResourceWrapper.toVehicleResource(RESOURCE_PROVIDER, null, null));
			}
		});
	}
}
