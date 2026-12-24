package io.th0rgal.oraxen.pack.generation;

import com.google.gson.JsonObject;
import io.th0rgal.oraxen.api.OraxenFurniture;
import io.th0rgal.oraxen.api.OraxenItems;
import io.th0rgal.oraxen.configs.AppearanceMode;
import io.th0rgal.oraxen.items.ItemBuilder;
import io.th0rgal.oraxen.items.OraxenMeta;
import io.th0rgal.oraxen.mechanics.provided.gameplay.furniture.FurnitureMechanic;
import io.th0rgal.oraxen.utils.VersionUtil;
import io.th0rgal.oraxen.utils.VirtualFile;
import io.th0rgal.oraxen.utils.logs.Logs;
import org.bukkit.Material;
import org.bukkit.util.Vector;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import static io.th0rgal.oraxen.pack.generation.ResourcePack.writeStringToVirtual;

/** Generates pack assets for registered items and their furniture variants. */
final class ItemAssetGenerator {
    private ItemAssetGenerator() {}

    static void generate(boolean multiVersion) {
        Map<Material, List<TexturedItem>> items = generateModels();
        boolean modernServer = VersionUtil.atOrAbove("1.21.4");
        if (modernServer) AppearanceMode.validateAndLogWarnings();

        // Multi-version packs need both formats even when the server uses only one.
        boolean itemDefinitions = multiVersion || (modernServer && AppearanceMode.isItemPropertiesEnabled());
        boolean vanillaDefinitions = multiVersion
                || (modernServer && AppearanceMode.shouldGenerateVanillaItemDefinitions());
        boolean predicates = multiVersion || !modernServer || AppearanceMode.shouldGenerateLegacyPredicates();

        Map<Material, List<TexturedItem>> itemModels = new HashMap<>();
        Map<Material, List<ItemBuilder>> modelDataItems = new HashMap<>();
        items.forEach((material, group) -> {
            List<TexturedItem> models = new ArrayList<>();
            List<ItemBuilder> modelData = new ArrayList<>();
            for (TexturedItem item : group) {
                OraxenMeta meta = item.builder().getOraxenMeta();
                if (itemDefinitions && !meta.isExcludedFromItemModel()) models.add(item);
                if ((vanillaDefinitions || predicates) && !meta.isExcludedFromPredicates()) modelData.add(item.builder());
            }
            if (!models.isEmpty()) itemModels.put(material, models);
            if (!modelData.isEmpty()) modelDataItems.put(material, modelData);
        });

        itemModels.forEach(ItemAssetGenerator::generateModelDefinitions);
        if (vanillaDefinitions) generateVanillaItemDefinitions(modelDataItems);
        if (predicates) modelDataItems.forEach(ItemAssetGenerator::generatePredicates);
    }

    private static Map<String, ItemBuilder> getRenderItems() {
        Map<String, ItemBuilder> items = new LinkedHashMap<>();
        for (Map.Entry<String, ItemBuilder> entry : OraxenItems.getEntries()) {
            items.put(entry.getKey(), entry.getValue());
            FurnitureMechanic furniture = OraxenFurniture.getFurnitureMechanic(entry.getKey());
            if (furniture != null)
                items.putAll(furniture.getAppearanceRenderItems(entry.getValue().getType()));
        }
        return items;
    }

    private static Map<Material, List<TexturedItem>> generateModels() {
        Map<Material, List<TexturedItem>> items = new HashMap<>();
        for (Map.Entry<String, ItemBuilder> entry : getRenderItems().entrySet()) {
            ItemBuilder item = entry.getValue();
            OraxenMeta meta = item.getOraxenMeta();
            if (meta == null || !meta.hasPackInfos()) continue;

            if (meta.shouldGenerateModel()) {
                writeStringToVirtual(meta.getModelPath(), meta.getModelName() + ".json",
                        new ModelGenerator(meta).getJson().toString());
            }
            items.computeIfAbsent(item.getType(), ignored -> new ArrayList<>())
                    .add(new TexturedItem(entry.getKey(), item));
        }

        // Stable sort preserves encounter order for equal custom model data.
        for (List<TexturedItem> group : items.values())
            group.sort(Comparator.comparingInt(TexturedItem::customModelData));
        return items;
    }

    private record TexturedItem(String id, ItemBuilder builder) {
        int customModelData() {
            return Objects.requireNonNullElse(builder.getOraxenMeta().getCustomModelData(), 0);
        }
    }

    private static void generateModelDefinitions(Material material, List<TexturedItem> items) {
        for (TexturedItem item : items) {
            OraxenMeta meta = item.builder().getOraxenMeta();
            ModelDefinitionGenerator generator = new ModelDefinitionGenerator(meta, material);
            writeStringToVirtual("assets/oraxen/items", item.id() + ".json", generator.toJSON().toString());
            meta.getAdditionalModels().forEach((key, path) ->
                    writeStringToVirtual("assets/oraxen/items", item.id() + "/" + key + ".json",
                            ModelDefinitionGenerator.createAlias(path).toString()));
        }
    }

    private static void generateVanillaItemDefinitions(Map<Material, List<ItemBuilder>> items) {
        boolean useSelect = AppearanceMode.shouldUseSelectForVanillaItemDefs();
        boolean includeBothModes = AppearanceMode.shouldUseBothDispatchModes();
        items.forEach((material, group) -> {
            VanillaItemDefinitionGenerator generator = new VanillaItemDefinitionGenerator(
                    material, group, useSelect, includeBothModes);
            writeStringToVirtual("assets/minecraft/items", generator.getFileName(), generator.toJSON().toString());

            if (material != Material.SHIELD) return;

            // Only 26.1 and later need the mirrored vanilla shield fallback.
            String mirrored = new VanillaItemDefinitionGenerator(
                    material, group, useSelect, includeBothModes, true).toJSON().toString();
            for (ShaderOverlay overlay : ShaderOverlay.values()) {
                if (overlay.minFormat() >= ShaderOverlay.V26.minFormat())
                    writeStringToVirtual(overlay.directory() + "/assets/minecraft/items", generator.getFileName(), mirrored);
            }
        });
    }

    private static void generatePredicates(Material material, List<ItemBuilder> items) {
        PredicatesGenerator generator = new PredicatesGenerator(material, items);
        String path = generator.getVanillaModelName(material) + ".json";
        writeStringToVirtual("assets/minecraft/models", path, generator.toJSON().toString());
    }

    /** Applies furniture scale after collecting the models supplied by the pack. */
    static void applyArmorStandModelOverrides(List<VirtualFile> output) {
        Map<String, Vector> scaleByModelPath = new LinkedHashMap<>();
        for (Map.Entry<String, ItemBuilder> entry : getRenderItems().entrySet()) {
            OraxenMeta meta = entry.getValue().getOraxenMeta();
            if (meta == null || !meta.hasPackInfos() || !meta.hasArmorStandHeadScale()) continue;

            String modelFilePath = meta.getModelPath() + "/" + meta.getModelName() + ".json";
            Vector newScale = meta.getArmorStandHeadScale();
            Vector existingScale = scaleByModelPath.put(modelFilePath, newScale);
            if (existingScale != null && !sameScale(existingScale, newScale)) {
                Logs.logWarning("Multiple armor-stand furniture items target the model <blue>" + modelFilePath + "</blue> with different scale values.");
                Logs.logWarning("Using the latest configured scale from item <gold>" + entry.getKey(), true);
            }
        }

        if (scaleByModelPath.isEmpty()) return;
        for (VirtualFile file : output) {
            Vector scale = scaleByModelPath.get(file.getPath());
            if (scale == null) continue;

            JsonObject model = file.toJsonObject();
            if (model == null) continue;

            ModelGenerator.applyHeadScale(model, scale);
            file.closeUnreadInput();
            file.setInputStream(new ByteArrayInputStream(model.toString().getBytes(StandardCharsets.UTF_8)));
        }
    }

    private static boolean sameScale(Vector first, Vector second) {
        return Double.compare(first.getX(), second.getX()) == 0
                && Double.compare(first.getY(), second.getY()) == 0
                && Double.compare(first.getZ(), second.getZ()) == 0;
    }
}
