package org.mtr.servlet;

import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;
import org.apache.commons.io.IOUtils;
import org.jspecify.annotations.Nullable;
import org.mtr.MTR;
import org.mtr.client.CustomResourceLoader;
import org.mtr.core.serializer.JsonReader;
import org.mtr.core.tool.Utilities;
import org.mtr.legacy.resource.CustomResourcesConverter;
import org.mtr.libraries.com.google.gson.JsonObject;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.Object2IntLinkedOpenHashMap;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.Object2ObjectAVLTreeMap;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.Object2ObjectArrayMap;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.Object2ObjectMap;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.ObjectAVLTreeSet;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.ObjectArrayList;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.ObjectSortedSet;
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

	/**
	 * The {@code pack.png} of the uploaded resource pack
	 */
	private static byte @Nullable [] packIcon;

	private static final String PACK_ICON_FILE = "pack.png";
	private static final String PACK_INFO_FILE = "pack.mcmeta";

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
		JSON_FILES.clear();
		packIcon = null;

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
				byte[] packIconBytes = null;
				final Object2ObjectAVLTreeMap<String, String> jsonCache = new Object2ObjectAVLTreeMap<>();
				final ObjectAVLTreeSet<String> unusedFiles = new ObjectAVLTreeSet<>();
				final ObjectArrayList<Runnable> resourceUploadTasks = new ObjectArrayList<>();
				String lastNameRead = "";

				try (final ZipInputStream zipInputStream = new ZipInputStream(part.getInputStream())) {
					ZipEntry zipEntry;

					while ((zipEntry = zipInputStream.getNextEntry()) != null) {
						if (zipEntry.isDirectory() || isMacMetadata(zipEntry.getName())) {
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
							unusedFiles.add(zipEntry.getName());
						} else if (zipEntry.getName().equals(PACK_ICON_FILE)) {
							packIconBytes = bytes;
						} else if (!zipEntry.getName().equals(PACK_INFO_FILE)) { // Each export writes a new one
							unusedFiles.add(zipEntry.getName());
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
				final byte[] newPackIcon = packIconBytes;
				runWithReloadScreen(httpServletResponse, asyncContext, () -> {
					final ObjectArrayList<VehicleResourceWrapper> vehicles = new ObjectArrayList<>();
					final CustomResources customResources = CustomResourcesConverter.convert(newCustomResourcesObject, identifier -> {
						final String uploadedJson = jsonCache.get(identifier.toString());
						if (uploadedJson == null) {
							return ResourceManagerHelper.readResource(identifier);
						} else {
							JSON_FILES.put(identifier.toString(), uploadedJson);
							unusedFiles.remove(identifierToPath(identifier.toString()));
							return uploadedJson;
						}
					});
					customResources.iterateVehicles(vehicleResource -> vehicles.add(vehicleResource.toVehicleResourceWrapper()));
					resourceWrapper = new ResourceWrapper(vehicles, new ObjectArrayList<>(), new ObjectArrayList<>(), CustomResourceLoader.getMinecraftModelResources(), CustomResourceLoader.getTextureResources());
					packIcon = newPackIcon;
					addOmittedResources(resourceWrapper, customResources, unusedFiles);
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
	 * Only vehicles can be edited and exported, so the website must be able to tell what else the uploaded resource pack contained.
	 */
	private static void addOmittedResources(ResourceWrapper newResourceWrapper, CustomResources customResources, ObjectSortedSet<String> unusedFiles) {
		final Object2IntLinkedOpenHashMap<String> counts = new Object2IntLinkedOpenHashMap<>();
		customResources.iterateSigns(signResource -> counts.addTo("sign", 1));
		customResources.iterateRails(railResource -> counts.addTo("rail", 1));
		customResources.iterateObjects(objectResource -> counts.addTo("object", 1));
		customResources.iterateLifts(liftResource -> counts.addTo("lift", 1));
		counts.forEach((name, count) -> newResourceWrapper.addOmittedResource(String.format("%s %s%s", count, name, count == 1 ? "" : "s")));

		// A resource pack can have hundreds of sounds, so only show their folder
		final Object2IntLinkedOpenHashMap<String> folderCounts = new Object2IntLinkedOpenHashMap<>();
		unusedFiles.forEach(path -> {
			final String[] pathSplit = path.split("/");
			if (pathSplit.length > 3) {
				folderCounts.addTo(String.join("/", pathSplit[0], pathSplit[1], pathSplit[2]), 1);
			} else {
				newResourceWrapper.addOmittedResource(path);
			}
		});
		folderCounts.forEach((folder, count) -> newResourceWrapper.addOmittedResource(String.format("%s file%s in %s", count, count == 1 ? "" : "s", folder)));
	}

	/**
	 * macOS adds hidden files to a zip. Some have the same extension as another file, but are not images or models.
	 */
	private static boolean isMacMetadata(String zipEntryName) {
		final String fileName = zipEntryName.substring(zipEntryName.lastIndexOf('/') + 1);
		return zipEntryName.startsWith("__MACOSX/") || fileName.startsWith("._") || fileName.equals(".DS_Store");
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
				final Object2ObjectArrayMap<String, String> jsonFilesToWrite = new Object2ObjectArrayMap<>();
				final ResourceProvider resourceProvider = new ResourceProvider() {
					@Override
					public String get(Identifier identifier) {
						// Most vehicles get new files, but those with a model that is also in the game still use the uploaded ones
						final String uploadedJson = JSON_FILES.get(identifier.toString());
						if (uploadedJson != null) {
							jsonFilesToWrite.put(identifier.toString(), uploadedJson);
						}
						return RESOURCE_PROVIDER.get(identifier);
					}

					@Override
					public byte[] getBytes(Identifier identifier) {
						return RESOURCE_PROVIDER.getBytes(identifier);
					}
				};
				new ResourceWrapper(new JsonReader(vehiclesFlattened), new ObjectArrayList<>(), new ObjectArrayList<>()).iterateVehicles(vehicleResourceWrapper -> vehicles.add(vehicleResourceWrapper.toVehicleResource(resourceProvider, modelPropertiesMap, positionDefinitionsMap)));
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
					writeToZipOutputStream(jsonFilesToWrite, zipOutputStream, json -> IOUtils.write(json, zipOutputStream, StandardCharsets.UTF_8));
					writeToZipOutputStream(MODELS, zipOutputStream, modelString -> IOUtils.write(modelString, zipOutputStream, StandardCharsets.UTF_8));
					writeToZipOutputStream(MODEL_BYTES, zipOutputStream, modelBytes -> IOUtils.write(modelBytes, zipOutputStream));
					writeToZipOutputStream(TEXTURES, zipOutputStream, textureBytes -> IOUtils.write(textureBytes, zipOutputStream));

					zipOutputStream.putNextEntry(new ZipEntry(String.format("assets/%s/%s.json", MTR.MOD_ID, CustomResourceLoader.CUSTOM_RESOURCES_ID)));
					IOUtils.write(Utilities.getJsonObjectFromData(customResources).toString(), zipOutputStream, StandardCharsets.UTF_8);

					zipOutputStream.putNextEntry(new ZipEntry(PACK_INFO_FILE));
					final JsonObject packInfoObject = new JsonObject();
					packInfoObject.addProperty("pack_format", ResourceManagerHelper.getResourcePackVersion());
					packInfoObject.addProperty("description", description);
					final JsonObject packObject = new JsonObject();
					packObject.add("pack", packInfoObject);
					IOUtils.write(Utilities.prettyPrint(packObject), zipOutputStream, StandardCharsets.UTF_8);

					zipOutputStream.putNextEntry(new ZipEntry(PACK_ICON_FILE));
					IOUtils.write(packIcon == null ? ResourceManagerHelper.readResourceBytes(Identifier.fromNamespaceAndPath(MTR.MOD_ID, "textures/block/sign/logo_grayscale.png")) : packIcon, zipOutputStream);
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
