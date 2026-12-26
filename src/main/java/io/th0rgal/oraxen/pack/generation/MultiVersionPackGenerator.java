package io.th0rgal.oraxen.pack.generation;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import io.th0rgal.oraxen.OraxenPlugin;
import io.th0rgal.oraxen.api.events.OraxenPackGeneratedEvent;
import io.th0rgal.oraxen.configs.Settings;
import io.th0rgal.oraxen.utils.MinecraftVersion;
import io.th0rgal.oraxen.utils.HashUtils;
import io.th0rgal.oraxen.utils.PlatformCapabilities;
import io.th0rgal.oraxen.utils.SchedulerUtil;
import io.th0rgal.oraxen.utils.SemanticServerVersion;
import io.th0rgal.oraxen.utils.VirtualFile;
import io.th0rgal.oraxen.utils.ZipUtils;
import io.th0rgal.oraxen.utils.logs.Logs;

import java.io.File;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.Collection;
import java.util.List;
import java.util.Map;

/**
 * Generates multiple versions of resource packs for different Minecraft client versions.
 * This allows servers to serve version-appropriate packs to players using ViaVersion.
 *
 * <h2>Architecture Overview</h2>
 *
 * <p>The multi-version pack system consists of several components:
 *
 * <ul>
 *   <li><b>MultiVersionPackGenerator</b> (this class) - Generates multiple pack ZIP files, each with
 *       a different pack_format in pack.mcmeta to target specific Minecraft versions.</li>
 *   <li><b>PackVersionManager</b> - Manages the mapping of Minecraft versions to pack formats
 *       and provides version lookup functionality.</li>
 *   <li><b>PackVersion</b> - Represents a single pack version with its format number and
 *       supported format range.</li>
 *   <li><b>MinecraftRelease</b> - Maps Minecraft versions and network protocols to pack formats.</li>
 *   <li><b>PlayerVersionDetector</b> - Detects player client versions using the ViaVersion API.</li>
 *   <li><b>MultiVersionPackSender</b> - Sends the appropriate pack version to each player based on their client.</li>
 *   <li><b>MultiVersionUploadManager</b> - Handles uploading all pack versions to the hosting provider.</li>
 * </ul>
 *
 * <h2>Flow</h2>
 *
 * <ol>
 *   <li>ResourcePack.generate() checks if multi-version mode is enabled</li>
 *   <li>If enabled, MultiVersionPackGenerator.generateMultipleVersions() is called</li>
 *   <li>VirtualFiles are materialized to byte arrays to allow reuse across multiple packs</li>
 *   <li>For each target Minecraft version, a pack ZIP is created with appropriate pack.mcmeta</li>
 *   <li>MultiVersionUploadManager uploads all pack versions to the hosting provider</li>
 *   <li>MultiVersionPackSender registers to listen for player joins</li>
 *   <li>When a player joins, their client version is detected and the appropriate pack is sent</li>
 * </ol>
 *
 * <h2>Configuration</h2>
 *
 * <p>Enable multi-version packs in settings.yml:
 * <pre>
 * Pack:
 *   generation:
 *     multi_version_packs: true
 *   upload:
 *     type: lobfile  # self-host is not supported for multi-version
 * </pre>
 *
 * @see PackVersionManager
 * @see PackVersion
 * @see io.th0rgal.oraxen.utils.MinecraftRelease
 * @see PlayerVersionDetector
 * @see io.th0rgal.oraxen.pack.dispatch.MultiVersionPackSender
 * @see io.th0rgal.oraxen.pack.upload.MultiVersionUploadManager
 */
public class MultiVersionPackGenerator {

    private static final MinecraftVersion GENERATED_CORE_SHADER_MIN_VERSION = new MinecraftVersion("1.21.4");
    private static final String BLOCKS_ATLAS_PATH = "assets/minecraft/atlases/blocks.json";
    private static final String ITEMS_ATLAS_PATH = "assets/minecraft/atlases/items.json";

    private final File packFolder;
    private final File legacyPack;
    private final PackVersionManager versionManager;
    private final Map<String, String> generatedCoreShaderHashes;

    public MultiVersionPackGenerator(File packFolder) {
        this(packFolder, Collections.emptyMap());
    }

    public MultiVersionPackGenerator(File packFolder, Map<String, String> generatedCoreShaderHashes) {
        this(packFolder, PackOutputLocation.defaultFile(packFolder), generatedCoreShaderHashes);
    }

    MultiVersionPackGenerator(File packFolder, File legacyPack, Map<String, String> generatedCoreShaderHashes) {
        this.packFolder = packFolder;
        this.legacyPack = legacyPack;
        String packName = legacyPack.equals(PackOutputLocation.defaultFile(packFolder))
                ? "pack" : PackOutputLocation.packName(legacyPack);
        this.versionManager = new PackVersionManager(legacyPack.getParentFile(), packName);
        this.generatedCoreShaderHashes = Map.copyOf(generatedCoreShaderHashes);
    }

    /**
     * Generates multiple resource pack versions.
     * Each version will have a different pack.mcmeta with appropriate pack_format.
     *
     * @param output Virtual files to include in all pack versions
     * @param switchingFromSinglePack true if switching from single-pack mode (treat as reload)
     * @return whether the legacy pack.zip was written
     */
    public boolean generateMultipleVersions(List<VirtualFile> output, boolean switchingFromSinglePack) {
        return generateMultipleVersions(output, switchingFromSinglePack, new JsonArray());
    }

    public boolean generateMultipleVersions(List<VirtualFile> output, boolean switchingFromSinglePack, JsonArray generatedOverlayEntries) {
        Logs.logInfo("The multi-version resource packs are being generated.");

        // Fire event to allow modifications before generation
        OraxenPackGeneratedEvent event = new OraxenPackGeneratedEvent(output);
        event.callEvent();
        output = event.getOutput();
        UnprotectedPackWriter.writeConfigured(output, packFolder);
        PackObfuscator.obfuscate(output);
        PackPipeline.sparsifyGeneratedOverlays(output, generatedOverlayEntries);

        // Define which pack versions to generate
        versionManager.definePackVersions();

        // Set server pack version based on current server version
        // MinecraftVersion.getVersion() returns "1.21.0" format directly
        String versionString = MinecraftVersion.getCurrentVersion().getVersion();
        versionManager.setServerPackVersion(versionString);

        // Materialize all VirtualFile InputStreams to byte arrays ONCE
        // This prevents stream consumption issues when reusing files across multiple pack versions
        List<MaterializedFile> materializedFiles = new java.util.ArrayList<>();
        JsonObject originalMcmeta = null;
        boolean hasRootMcmeta = false;
        boolean unreadable = false;
        for (VirtualFile file : output) {
            try (InputStream inputStream = file.getInputStream()) {
                byte[] content = org.apache.commons.io.IOUtils.toByteArray(inputStream);
                String path = file.getPath();
                materializedFiles.add(new MaterializedFile(path, content));
                boolean rootMcmeta = "pack.mcmeta".equals(path);
                if (rootMcmeta || (!hasRootMcmeta && isPackMcmeta(path))) {
                    try {
                        String mcmetaContent = new String(content, StandardCharsets.UTF_8);
                        originalMcmeta = JsonParser.parseString(mcmetaContent).getAsJsonObject();
                        hasRootMcmeta = rootMcmeta;
                    } catch (Exception e) {
                        Logs.logWarning("The pack.mcmeta file at <blue>" + path + "</blue> could not be read.");
                        Logs.debug(e);
                    }
                }
            } catch (Exception e) {
                Logs.logError("Failed to read <blue>" + file.getPath() + "</blue>, keeping the previous packs");
                Logs.debug(e);
                unreadable = true;
            }
        }

        if (unreadable) return false;

        // Keep legacy pack.zip up to date for API callers using the same post-event
        // output content as the generated multi-version packs.
        boolean legacyWritten = writeLegacyPack(materializedFiles);

        // Generate each pack version
        Collection<PackVersion> versions = versionManager.getAllVersions();
        int successCount = 0;
        for (PackVersion packVersion : versions) {
            try {
                generatePackVersion(packVersion, materializedFiles, originalMcmeta);
                successCount++;
            } catch (Exception e) {
                packVersion.setBuildFailed(true);
                Logs.logError("Failed to generate pack for <blue>" + packVersion.getMinecraftVersion() + "</blue> because <blue>" + e.getMessage() + "</blue>");
                if (Settings.DEBUG.toBool()) {
                    Logs.debug(e);
                }
            }
        }

        if (successCount == versions.size()) {
            Logs.logSuccess("Generated <blue>" + successCount + "</blue> pack versions successfully");
        } else {
            Logs.logWarning("Generated <blue>" + successCount + "</blue>/<blue>" + versions.size() + "</blue> pack versions (<blue>" + (versions.size() - successCount) + "</blue> failed)");
        }

        // Upload and send packs to players
        uploadAndSendPacks(switchingFromSinglePack);
        return legacyWritten;
    }

    private void generatePackVersion(PackVersion packVersion, List<MaterializedFile> materializedFiles, JsonObject originalMcmeta) {
        Logs.logInfo("Generating pack for Minecraft <blue>" + packVersion.getMinecraftVersion() + "</blue> (format <blue>" + packVersion.getPackFormat() + "</blue>)");

        MinecraftVersion minecraftVersion = new MinecraftVersion(packVersion.getMinecraftVersion());
        SemanticServerVersion target = minecraftVersion.toSemanticVersion();
        boolean supportsSplitAtlas = PlatformCapabilities.supportsSplitItemAtlas(target);
        byte[] itemsAtlasBytes = supportsSplitAtlas ? null : findMaterializedContent(materializedFiles, ITEMS_ATLAS_PATH);

        // Create fresh VirtualFiles for this pack version
        List<VirtualFile> versionOutput = new java.util.ArrayList<>();
        for (MaterializedFile mFile : materializedFiles) {
            if (isPackMcmeta(mFile.path)) {
                continue;
            }
            if (!supportsSplitAtlas && ITEMS_ATLAS_PATH.equals(mFile.path)) {
                continue;
            }
            if (shouldExcludeGeneratedCoreShader(minecraftVersion, mFile.path, mFile.content)) {
                continue;
            }
            byte[] content = (!supportsSplitAtlas && BLOCKS_ATLAS_PATH.equals(mFile.path))
                    ? AtlasGenerator.mergeSplitAtlasesForLegacyTarget(mFile.content, itemsAtlasBytes)
                    : mFile.content;
            // Create fresh InputStream for this pack version
            java.io.ByteArrayInputStream freshStream = new java.io.ByteArrayInputStream(content);
            String path = mFile.path;
            String parentFolder = path.contains("/") ? path.substring(0, path.lastIndexOf("/")) : "";
            String name = path.contains("/") ? path.substring(path.lastIndexOf("/") + 1) : path;
            versionOutput.add(new VirtualFile(parentFolder, name, freshStream));
        }

        if (isMcmetaGenerationDisabled()) {
            addOriginalPackMcmeta(versionOutput, materializedFiles);
        } else {
            // Create pack.mcmeta for this version (preserving user customizations from the original)
            versionOutput.add(createPackMcmeta(packVersion, originalMcmeta));
        }

        TextureScrambler.applyIfEnabled(versionOutput, target);

        // Generate the zip file
        File packFile = packVersion.getPackFile();
        if (!ZipUtils.writeZipFile(packFile, versionOutput)) {
            throw new IllegalStateException("Failed to write " + packFile.getName());
        }

        Logs.logSuccess("The pack file <blue>" + packFile.getName() + "</blue> was created with a size of <blue>" + formatFileSize(packFile.length()) + "</blue>.");
    }

    private void addOriginalPackMcmeta(List<VirtualFile> versionOutput, List<MaterializedFile> materializedFiles) {
        for (MaterializedFile mFile : materializedFiles) {
            if (!isPackMcmeta(mFile.path)) {
                continue;
            }

            versionOutput.add(new VirtualFile("", "pack.mcmeta", new java.io.ByteArrayInputStream(mFile.content)));
            return;
        }
    }

    private VirtualFile createPackMcmeta(PackVersion packVersion, JsonObject originalMcmeta) {
        JsonObject mcmeta = PackMcmetaUtils.createPackMcmeta(
            packVersion.getPackFormat(),
            packVersion.getMinFormatInclusive(),
            packVersion.getMaxFormatInclusive(),
            originalMcmeta
        );

        return PackMcmetaUtils.toVirtualFile(mcmeta);
    }

    private boolean writeLegacyPack(List<MaterializedFile> materializedFiles) {
        try {
            boolean supportsSplitAtlas = PlatformCapabilities.supportsSplitItemAtlas(PlatformCapabilities.currentVersion());
            byte[] itemsAtlasBytes = supportsSplitAtlas ? null : findMaterializedContent(materializedFiles, ITEMS_ATLAS_PATH);
            List<VirtualFile> legacyOutput = new java.util.ArrayList<>(materializedFiles.size());
            for (MaterializedFile mFile : materializedFiles) {
                if (!supportsSplitAtlas && ITEMS_ATLAS_PATH.equals(mFile.path)) {
                    continue;
                }
                byte[] content = (!supportsSplitAtlas && BLOCKS_ATLAS_PATH.equals(mFile.path))
                        ? AtlasGenerator.mergeSplitAtlasesForLegacyTarget(mFile.content, itemsAtlasBytes)
                        : mFile.content;
                java.io.ByteArrayInputStream stream = new java.io.ByteArrayInputStream(content);
                String path = mFile.path;
                String parentFolder = path.contains("/") ? path.substring(0, path.lastIndexOf("/")) : "";
                String name = path.contains("/") ? path.substring(path.lastIndexOf("/") + 1) : path;
                legacyOutput.add(new VirtualFile(parentFolder, name, stream));
            }
            TextureScrambler.applyIfEnabled(legacyOutput, PlatformCapabilities.currentVersion());
            if (ZipUtils.writeZipFile(legacyPack, legacyOutput)) return true;
            Logs.logWarning("Kept the previous <blue>" + legacyPack.getName() + "</blue> in multi-version mode");
        } catch (Exception e) {
            Logs.logWarning("Failed to refresh legacy pack.zip in multi-version mode because <blue>" + e.getMessage() + "</blue>");
            if (Settings.DEBUG.toBool()) {
                Logs.debug(e);
            }
        }
        return false;
    }

    private byte[] findMaterializedContent(List<MaterializedFile> materializedFiles, String targetPath) {
        for (MaterializedFile mFile : materializedFiles) {
            if (targetPath.equals(mFile.path)) {
                return mFile.content;
            }
        }
        return null;
    }

    private boolean isPackMcmeta(String path) {
        return "pack.mcmeta".equals(path) || path.endsWith("/pack.mcmeta");
    }

    private boolean shouldExcludeGeneratedCoreShader(MinecraftVersion minecraftVersion, String path, byte[] content) {
        if (generatedCoreShaderHashes.isEmpty()) {
            return false;
        }

        if (minecraftVersion.isAtLeast(GENERATED_CORE_SHADER_MIN_VERSION)) {
            return false;
        }

        String generatedHash = generatedCoreShaderHashes.get(path);
        return generatedHash != null && generatedHash.equals(HashUtils.sha256(content));
    }

    private boolean isMcmetaGenerationDisabled() {
        return !Boolean.TRUE.equals(Settings.GENERATE_MCMETA.getValue());
    }

    private void uploadAndSendPacks(boolean switchingFromSinglePack) {
        SchedulerUtil.runTask(() -> {
            io.th0rgal.oraxen.pack.upload.MultiVersionUploadManager uploadManager = OraxenPlugin.get().getMultiVersionUploadManager();
            // Detect reload: either the multi-version manager already existed (re-generation),
            // or we are switching from single-pack mode.
            boolean isReload = uploadManager != null || switchingFromSinglePack;
            if (uploadManager == null) {
                uploadManager = new io.th0rgal.oraxen.pack.upload.MultiVersionUploadManager(OraxenPlugin.get());
                OraxenPlugin.get().setMultiVersionUploadManager(uploadManager);
            }
            // Replaces the single-pack manager, which kept serving players during generation.
            OraxenPlugin.get().setUploadManager(null);
            uploadManager.uploadAndSendToPlayers(versionManager, isReload, isReload);
        });
    }

    private String formatFileSize(long bytes) {
        if (bytes < 1024) return bytes + " B";
        if (bytes < 1024 * 1024) return String.format("%.1f KB", bytes / 1024.0);
        return String.format("%.1f MB", bytes / (1024.0 * 1024.0));
    }

    /**
     * Helper class to hold materialized file data (path and content bytes).
     * Used to prevent InputStream consumption issues when generating multiple pack versions.
     */
    private static class MaterializedFile {
        final String path;
        final byte[] content;

        MaterializedFile(String path, byte[] content) {
            this.path = path;
            this.content = content;
        }
    }
}
