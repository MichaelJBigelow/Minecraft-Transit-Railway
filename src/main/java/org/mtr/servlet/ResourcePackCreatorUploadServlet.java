package org.mtr.servlet;

import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;
import org.apache.commons.io.IOUtils;
import org.mtr.MTR;
import org.mtr.client.CustomResourceLoader;
import org.mtr.core.serializer.JsonReader;
import org.mtr.core.tool.Utilities;
import org.mtr.legacy.resource.CustomResourcesConverter;
import org.mtr.libraries.com.google.gson.JsonObject;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.Object2ObjectAVLTreeMap;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.Object2ObjectArrayMap;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.Object2ObjectMap;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.ObjectArrayList;
import org.mtr.libraries.jakarta.servlet.AsyncContext;
import org.mtr.libraries.jakarta.servlet.http.HttpServletRequest;
import org.mtr.libraries.jakarta.servlet.http.HttpServletResponse;
import org.mtr.libraries.jakarta.servlet.http.Part;
import org.mtr.resource.*;
import org.mtr.tool.SystemHelper;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

public final class ResourcePackCreatorUploadServlet extends AbstractResourcePackCreatorServlet {

	@Override
	protected void doGet(HttpServletRequest httpServletRequest, HttpServletResponse httpServletResponse) {
		final AsyncContext asyncContext = httpServletRequest.startAsync();
		asyncContext.setTimeout(0);
		setEncoding(httpServletRequest, httpServletResponse);

		switch (httpServletRequest.getPathInfo()) {
			case "/reset":
				reset();
				runWithReloadScreen(httpServletResponse, asyncContext, () -> {
					CustomResourceLoader.reload();
					returnStandardResponse(httpServletResponse, asyncContext, null);
				});
				break;
			case "/export":
				export(httpServletRequest, httpServletResponse, asyncContext);
				break;
			default:
				returnErrorResponse(httpServletResponse, asyncContext);
				break;
		}
	}

	@Override
	protected void doPost(HttpServletRequest httpServletRequest, HttpServletResponse httpServletResponse) {
		final AsyncContext asyncContext = httpServletRequest.startAsync();
		asyncContext.setTimeout(0);
		setEncoding(httpServletRequest, httpServletResponse);

		switch (httpServletRequest.getPathInfo()) {
			case "/zip":
				reset();
				uploadZip(httpServletRequest, httpServletResponse, asyncContext);
				break;
			case "/resources":
				uploadResource(httpServletRequest, httpServletResponse, asyncContext);
				break;
			default:
				returnErrorResponse(httpServletResponse, asyncContext);
				break;
		}
	}

	private static void reset() {
		final ObjectArrayList<String> texturesToDestroy = new ObjectArrayList<>(TEXTURES.keySet());
		resourceWrapper = null;
		MODELS.clear();
		MODEL_BYTES.clear();
		TEXTURES.clear();

		try {
			Files.deleteIfExists(getBackupFile());
		} catch (Exception e) {
			MTR.LOGGER.error("Failed to delete Resource Pack Creator backup file", e);
		}

		final Minecraft minecraftClient = Minecraft.getInstance();
		minecraftClient.execute(() -> texturesToDestroy.forEach(texture -> {
			try {
				minecraftClient.getTextureManager().release(Identifier.parse(texture));
			} catch (Exception e) {
				MTR.LOGGER.error("Failed to release temporary texture [{}]", texture, e);
			}
		}));
	}

	private static void uploadZip(HttpServletRequest httpServletRequest, HttpServletResponse httpServletResponse, AsyncContext asyncContext) {
		try {
			for (final Part part : httpServletRequest.getParts()) {
				MTR.LOGGER.info("Processing {} uploaded from the Resource Pack Creator", part.getSubmittedFileName());
				JsonObject customResourcesObject = null;
				final Object2ObjectAVLTreeMap<String, String> jsonCache = new Object2ObjectAVLTreeMap<>();
				final ObjectArrayList<Runnable> resourceUploadTasks = new ObjectArrayList<>();
				String lastNameRead = "";

				try (final ZipInputStream zipInputStream = new ZipInputStream(part.getInputStream())) {
					ZipEntry zipEntry;

					while ((zipEntry = zipInputStream.getNextEntry()) != null) {
						if (isMacMetadata(zipEntry.getName())) {
							continue;
						}

						final String name = pathToIdentifier(zipEntry.getName());
						lastNameRead = name;
						MTR.LOGGER.debug("Reading {}", name);
						final byte[] bytes = IOUtils.toByteArray(zipInputStream);
						final String content = new String(bytes, StandardCharsets.UTF_8);

						if (name.equals(String.format("%s:%s.json", MTR.MOD_ID, CustomResourceLoader.CUSTOM_RESOURCES_ID))) {
							customResourcesObject = Utilities.parseJson(content);
						} else if (name.endsWith(".png") || name.endsWith(".bbmodel") || ModelResourceLoader.isSupportedModelResource(name) || name.endsWith(".mtl")) {
							resourceUploadTasks.add(() -> uploadResource(name, bytes, content));
						} else if (name.endsWith(".json")) {
							jsonCache.put(name, content);
						}

						zipInputStream.closeEntry();
					}
				} catch (Exception e) {
					MTR.LOGGER.error("Processing {} failed; last successful file read was {}", part.getSubmittedFileName(), lastNameRead, e);
				}

				if (customResourcesObject == null) {
					MTR.LOGGER.error("[{}] does not contain a valid [assets/{}/{}.json]", part.getSubmittedFileName(), MTR.MOD_ID, CustomResourceLoader.CUSTOM_RESOURCES_ID);
					break;
				}

				final JsonObject newCustomResourcesObject = customResourcesObject;
				runWithReloadScreen(httpServletResponse, asyncContext, () -> {
					final ObjectArrayList<VehicleResourceWrapper> vehicles = new ObjectArrayList<>();
					CustomResourcesConverter.convert(newCustomResourcesObject, identifier -> jsonCache.getOrDefault(identifier.toString(), ResourceManagerHelper.readResource(identifier))).iterateVehicles(vehicleResource -> vehicles.add(vehicleResource.toVehicleResourceWrapper()));
					resourceWrapper = new ResourceWrapper(vehicles, new ObjectArrayList<>(), new ObjectArrayList<>(), CustomResourceLoader.getMinecraftModelResources(), CustomResourceLoader.getTextureResources());
					resourceUploadTasks.forEach(Runnable::run);
					returnStandardResponse(httpServletResponse, asyncContext, "");
				});
				return;
			}
		} catch (Exception e) {
			MTR.LOGGER.error("Failed to process uploaded resource pack", e);
		}

		returnErrorResponse(httpServletResponse, asyncContext);
	}

	private static void uploadResource(HttpServletRequest httpServletRequest, HttpServletResponse httpServletResponse, AsyncContext asyncContext) {
		if (resourceWrapper == null) {
			MTR.LOGGER.error("Failed to process uploaded resources, no resource pack is open in the Resource Pack Creator");
		} else {
			resourceWrapper.clearFailedResources();
			try {
				for (final Part part : httpServletRequest.getParts()) {
					try (final InputStream inputStream = part.getInputStream()) {
						final byte[] bytes = IOUtils.toByteArray(inputStream);
						uploadResource(String.format("%s:%s", MTR.MOD_ID, part.getSubmittedFileName()), bytes, new String(bytes, StandardCharsets.UTF_8));
					} catch (Exception e) {
						MTR.LOGGER.error("Failed to receive uploaded resource [{}]", part.getSubmittedFileName(), e);
						resourceWrapper.addFailedResource(part.getSubmittedFileName());
					}
				}
				returnStandardResponse(httpServletResponse, asyncContext, null);
				return;
			} catch (Exception e) {
				MTR.LOGGER.error("Failed to process uploaded resources", e);
			}
		}

		returnErrorResponse(httpServletResponse, asyncContext);
	}

	/**
	 * macOS adds a hidden file for each file in a zip. They have the same extension, but are not images or models.
	 */
	private static boolean isMacMetadata(String zipEntryName) {
		return zipEntryName.startsWith("__MACOSX/") || zipEntryName.substring(zipEntryName.lastIndexOf('/') + 1).startsWith("._");
	}

	private static void export(HttpServletRequest httpServletRequest, HttpServletResponse httpServletResponse, AsyncContext asyncContext) {
		final String name = httpServletRequest.getParameter("name");
		final String description = httpServletRequest.getParameter("description");

		if (resourceWrapper != null && name != null && description != null) {
			final JsonObject vehiclesFlattened = resourceWrapper.flatten();
			Minecraft.getInstance().execute(() -> {
				final ObjectArrayList<VehicleResource> vehicles = new ObjectArrayList<>();
				final Object2ObjectArrayMap<String, ModelProperties> modelPropertiesMap = new Object2ObjectArrayMap<>();
				final Object2ObjectArrayMap<String, PositionDefinitions> positionDefinitionsMap = new Object2ObjectArrayMap<>();
				new ResourceWrapper(new JsonReader(vehiclesFlattened), new ObjectArrayList<>(), new ObjectArrayList<>()).iterateVehicles(vehicleResourceWrapper -> vehicles.add(vehicleResourceWrapper.toVehicleResource(RESOURCE_PROVIDER, modelPropertiesMap, positionDefinitionsMap)));
				final CustomResources customResources = new CustomResources(vehicles, new ObjectArrayList<>());
				final String resourcePackFolder = String.format("%s/resourcepacks", Minecraft.getInstance().gameDirectory);
				final String filePath = String.format("%s/%s-%s.zip", resourcePackFolder, name, DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss").format(LocalDateTime.now()));
				MTR.LOGGER.info("Exporting Resource Pack at {}", filePath);

				try (
					final FileOutputStream fileOutputStream = new FileOutputStream(filePath);
					final ZipOutputStream zipOutputStream = new ZipOutputStream(fileOutputStream)
				) {
					writeToZipOutputStream(modelPropertiesMap, zipOutputStream, modelProperties -> IOUtils.write(Utilities.getJsonObjectFromData(modelProperties).toString(), zipOutputStream, StandardCharsets.UTF_8));
					writeToZipOutputStream(positionDefinitionsMap, zipOutputStream, positionDefinitions -> IOUtils.write(Utilities.getJsonObjectFromData(positionDefinitions).toString(), zipOutputStream, StandardCharsets.UTF_8));
					writeToZipOutputStream(MODELS, zipOutputStream, modelString -> IOUtils.write(modelString, zipOutputStream, StandardCharsets.UTF_8));
					writeToZipOutputStream(MODEL_BYTES, zipOutputStream, modelBytes -> IOUtils.write(modelBytes, zipOutputStream));
					writeToZipOutputStream(TEXTURES, zipOutputStream, textureBytes -> IOUtils.write(textureBytes, zipOutputStream));

					zipOutputStream.putNextEntry(new ZipEntry(String.format("assets/%s/%s.json", MTR.MOD_ID, CustomResourceLoader.CUSTOM_RESOURCES_ID)));
					IOUtils.write(Utilities.getJsonObjectFromData(customResources).toString(), zipOutputStream, StandardCharsets.UTF_8);

					zipOutputStream.putNextEntry(new ZipEntry("pack.mcmeta"));
					final JsonObject packInfoObject = new JsonObject();
					packInfoObject.addProperty("pack_format", ResourceManagerHelper.getResourcePackVersion());
					packInfoObject.addProperty("description", description);
					final JsonObject packObject = new JsonObject();
					packObject.add("pack", packInfoObject);
					IOUtils.write(Utilities.prettyPrint(packObject), zipOutputStream, StandardCharsets.UTF_8);

					ResourceManagerHelper.readResource(Identifier.fromNamespaceAndPath(MTR.MOD_ID, "textures/block/sign/logo_grayscale.png"), inputStream -> {
						try {
							zipOutputStream.putNextEntry(new ZipEntry("pack.png"));
							IOUtils.write(IOUtils.toByteArray(inputStream), zipOutputStream);
						} catch (Exception e) {
							MTR.LOGGER.error("Failed to write pack icon to [{}]", filePath, e);
						}
					});
				} catch (Exception e) {
					MTR.LOGGER.error("Failed to export resource pack to [{}]", filePath, e);
				}

				SystemHelper.openFile(new File(resourcePackFolder));
			});

			returnStandardResponse(httpServletResponse, asyncContext, null);
		} else {
			returnErrorResponse(httpServletResponse, asyncContext);
		}
	}

	private static <T> void writeToZipOutputStream(Object2ObjectMap<String, T> dataMap, ZipOutputStream zipOutputStream, DataConsumer<T> writeData) {
		dataMap.forEach((name, data) -> {
			try {
				zipOutputStream.putNextEntry(new ZipEntry(identifierToPath(name)));
				writeData.accept(data);
			} catch (Exception e) {
				MTR.LOGGER.error("Failed to write [{}] to exported resource pack", name, e);
			}
		});
	}

	private static String pathToIdentifier(String name) {
		final String[] nameSplit = name.split("/");
		if (nameSplit.length >= 3) {
			final String[] newNameSplit = new String[nameSplit.length - 2];
			System.arraycopy(nameSplit, 2, newNameSplit, 0, newNameSplit.length);
			return String.format("%s:%s", nameSplit[1], String.join("/", newNameSplit));
		} else {
			return "";
		}
	}

	private static String identifierToPath(String identifierString) {
		final String[] stringSplit = identifierString.split(":");
		if (stringSplit.length == 2) {
			return String.format("assets/%s/%s", stringSplit[0], stringSplit[1]);
		} else {
			MTR.LOGGER.error("Invalid identifier {}", identifierString);
			return MTR.randomString();
		}
	}

	@FunctionalInterface
	private interface DataConsumer<T> {
		void accept(T data) throws Exception;
	}
}
