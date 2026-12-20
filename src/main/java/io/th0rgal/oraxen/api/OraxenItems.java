package io.th0rgal.oraxen.api;

import io.th0rgal.oraxen.OraxenPlugin;
import io.th0rgal.oraxen.configs.Message;
import io.th0rgal.oraxen.configs.Settings;
import io.th0rgal.oraxen.items.ItemBuilder;
import io.th0rgal.oraxen.items.ItemLoader;
import io.th0rgal.oraxen.items.ModelData;
import io.th0rgal.oraxen.mechanics.MechanicFactory;
import io.th0rgal.oraxen.mechanics.MechanicsManager;
import io.th0rgal.oraxen.mechanics.provided.gameplay.block.VariationRegistry;
import io.th0rgal.oraxen.mechanics.provided.gameplay.furniture.FurnitureFactory;
import io.th0rgal.oraxen.pack.generation.DuplicationHandler;
import io.th0rgal.oraxen.utils.AdventureUtils;
import io.th0rgal.oraxen.utils.VersionUtil;
import io.th0rgal.oraxen.utils.logs.Logs;
import org.apache.commons.lang3.math.NumberUtils;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.components.JukeboxPlayableComponent;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;

import io.th0rgal.oraxen.mechanics.provided.misc.custom.CustomMechanic;
import io.th0rgal.oraxen.mechanics.provided.combat.trident.TridentMechanicFactory;
import io.th0rgal.oraxen.mechanics.provided.gameplay.furniture.FurnitureModelData;
import javax.annotation.Nullable;
import java.io.File;
import java.util.*;
import java.util.Map.Entry;
import java.util.stream.Collectors;
import java.util.stream.Stream;

public class OraxenItems {

    public static final NamespacedKey ITEM_ID = new NamespacedKey(OraxenPlugin.get(), "id");
    // Publish every registry view together so Folia region threads cannot observe a
    // mixture of generations while items reload.
    private static volatile RegistrySnapshot registry = RegistrySnapshot.empty();

    public static void loadItems() {
        try {
            var tridentFactory = TridentMechanicFactory.get();
            if (tridentFactory != null) tridentFactory.clearMechanics();
            VariationRegistry.resetSessionReservations();
            CustomMechanic.unregisterListeners();
            ItemLoader.MODEL_DATAS_BY_ID.clear();
            ModelData.DATAS.clear();
            OraxenPlugin.get().getConfigsManager().assignAllUsedModelDatas();
            FurnitureModelData.load(
                    new File(OraxenPlugin.get().getDataFolder(), "furniture-model-data.yml"));
            OraxenPlugin.get().getConfigsManager().parseAllItemTemplates();
            DuplicationHandler.convertOldMigrateItemConfig();

            // Test the environment for common compatibility issues before proceeding
            if (Settings.DEBUG.toBool()) {
                Logs.logInfo("Oraxen is testing server compatibility before loading items.");
                Logs.logInfo("  Running on Paper <blue>" + VersionUtil.isPaperServer() + "</blue>");
                Logs.logInfo("  Minecraft version <blue>" + Bukkit.getBukkitVersion() + "</blue>");

                // Check if JukeboxPlayableComponent is available
                try {
                    if (VersionUtil.atOrAbove("1.21")) {
                        JukeboxPlayableComponent component = new ItemStack(Material.MUSIC_DISC_CREATOR).getItemMeta()
                                .getJukeboxPlayable();
                        component.setShowInTooltip(true); // This will throw on incompatible servers
                        Logs.logInfo("  JukeboxPlayableComponent is available.");
                    } else {
                        Logs.logInfo("  JukeboxPlayableComponent is not available (MC < 1.21).");
                    }
                } catch (NoSuchMethodError | NoClassDefFoundError e) {
                    Logs.logWarning("  JukeboxPlayableComponent is not available (Missing method or class).");
                    Logs.logWarning("  Some features will be disabled; <blue>" + e.getMessage() + "</blue>");
                }
            }

            FurnitureFactory furnitureFactory = FurnitureFactory.isEnabled() ? FurnitureFactory.getInstance() : null;
            if (furnitureFactory != null) furnitureFactory.resetHitboxDebugWarnings();
            Map<File, Map<String, ItemBuilder>> loadedMap = OraxenPlugin.get().getConfigsManager().parseItemConfig();
            Map<String, ItemBuilder> loadedItemsById = new HashMap<>();
            Set<String> loadedItems = new HashSet<>();
            for (final Map<String, ItemBuilder> subMap : loadedMap.values()) {
                for (Entry<String, ItemBuilder> entry : subMap.entrySet()) {
                    if (!loadedItemsById.containsKey(entry.getKey()))
                        loadedItemsById.put(entry.getKey(), entry.getValue());
                }
                loadedItems.addAll(subMap.keySet());
            }
            ensureComponentDataHandled(loadedMap, loadedItemsById);
            loadedItemsById.forEach((id, builder) -> {
                var remainder = builder != null && builder.hasOraxenMeta() ? builder.getOraxenMeta().getCraftRemainder() : null;
                if (remainder != null && remainder.oraxenId() != null && !loadedItemsById.containsKey(remainder.oraxenId())) {
                    Logs.logWarning("The craft_remainder for the item <blue>" + id + "</blue> references the unknown Oraxen item <blue>" + remainder.oraxenId() + "</blue>.");
                    builder.getOraxenMeta().setCraftRemainder(null);
                }
            });
            // Allocate render model data during item loading, before Folia regions or async
            // pack generation can request furniture variants concurrently.
            for (String itemId : loadedItemsById.keySet()) {
                var furniture = furnitureFactory == null ? null : furnitureFactory.getMechanic(itemId);
                if (furniture != null) furniture.initializeAppearance(loadedItemsById);
            }
            registry = new RegistrySnapshot(immutableItemMap(loadedMap),
                    Collections.unmodifiableMap(new HashMap<>(loadedItemsById)),
                    Collections.unmodifiableSet(new HashSet<>(loadedItems)));
        } catch (Exception e) {
            Logs.logError("Failed to load Oraxen items.");
            Logs.logError("Error; <blue>" + e.getMessage() + "</blue>");
            if (Settings.DEBUG.toBool()) {
                Logs.debug(e);
            }
        }
    }

    /**
     * Resolves item references that cannot be handled until all items have loaded.
     */
    private static void ensureComponentDataHandled(Map<File, Map<String, ItemBuilder>> loadedMap,
                                                   Map<String, ItemBuilder> loadedItemsById) {
        if (!VersionUtil.atOrAbove("1.21"))
            return;

        for (Map<String, ItemBuilder> subMap : loadedMap.values()) {
            for (Map.Entry<String, ItemBuilder> entry : subMap.entrySet()) {
                if (entry.getValue() == null) continue;
                try {
                    entry.getValue().resolveUseRemainder(loadedItemsById::get);
                } catch (Exception e) {
                    // Isolate failures per item: one broken referenced item must not abort
                    // use_remainder resolution for every remaining item.
                    Logs.logWarning("Failed to resolve use_remainder for item \"<blue>" + entry.getKey() + "</blue>\" because <blue>" + e.getMessage() + "</blue>");
                    Logs.debug(e);
                }
            }
        }
    }

    private static Map<File, Map<String, ItemBuilder>> immutableItemMap(
            Map<File, Map<String, ItemBuilder>> loadedMap) {
        Map<File, Map<String, ItemBuilder>> immutableMap = new LinkedHashMap<>();
        loadedMap.forEach((file, fileItems) -> immutableMap.put(file,
                Collections.unmodifiableMap(new LinkedHashMap<>(fileItems))));
        return Collections.unmodifiableMap(immutableMap);
    }

    public static String getIdByItem(final ItemBuilder item) {
        return item.getCustomTag(ITEM_ID, PersistentDataType.STRING);
    }

    public static String getIdByItem(final ItemStack item) {
        if (item == null)
            return null;

        ItemMeta itemMeta = item.getItemMeta();
        if (itemMeta == null)
            return null;

        PersistentDataContainer container = itemMeta.getPersistentDataContainer();
        return container.isEmpty() ? null : container.get(ITEM_ID, PersistentDataType.STRING);
    }

    public static boolean exists(final String itemId) {
        return itemId != null && registry.items().contains(itemId);
    }

    public static boolean exists(final ItemStack itemStack) {
        String itemId = OraxenItems.getIdByItem(itemStack);
        return itemId != null && registry.items().contains(itemId);
    }

    public static Optional<ItemBuilder> getOptionalItemById(final String id) {
        return id == null ? Optional.empty() : Optional.ofNullable(registry.itemById().get(id));
    }

    public static ItemBuilder getItemById(final String id) {
        return getOptionalItemById(id).orElse(null);
    }

    public static ItemBuilder getBuilderByItem(ItemStack item) {
        return getItemById(getIdByItem(item));
    }

    public static List<ItemBuilder> getUnexcludedItems() {
        return itemStream().filter(OraxenItems::shouldShowInInventory)
                .toList();
    }

    public static List<ItemBuilder> getUnexcludedItems(final File file) {
        Map<String, ItemBuilder> fileItems = registry.map().get(file);
        if (fileItems == null) return List.of();
        return fileItems.values().stream().filter(OraxenItems::shouldShowInInventory).toList();
    }

    private static boolean shouldShowInInventory(@Nullable ItemBuilder item) {
        return item != null && item.hasOraxenMeta() && !item.getOraxenMeta().isExcludedFromInventory();
    }

    public static List<ItemStack> getItemStacksByName(final List<List<String>> lists) {
        return lists.stream().map(list -> {
            ItemStack itemStack = new ItemStack(Material.AIR);
            int amount = 0;
            for (String line : list) {
                String[] param = line.split(":", 2);
                if (param.length < 2) {
                    Logs.logWarning("Skipping item line \"<blue>" + param[0] + "</blue>\" without a \"key:value\" format.");
                    continue;
                }
                switch (param[0].toLowerCase(Locale.ROOT)) {
                    case "type" -> {
                        if (exists(param[1]))
                            itemStack = getItemById(param[1]).build().clone();
                        else
                            Message.ITEM_NOT_FOUND.log(AdventureUtils.tagResolver("item", param[1]));
                    }
                    case "amount" -> {
                        int parsed = NumberUtils.toInt(param[1], 0);
                        if (parsed > 0) amount = parsed;
                        else Logs.logWarning("Ignoring invalid item amount \"<blue>" + param[1] + "</blue>\", it must be greater than 0.");
                    }
                }
            }
            if (amount > 0) itemStack.setAmount(amount);
            return itemStack;
        }).toList();
    }

    public static boolean hasMechanic(String itemID, String mechanicID) {
        MechanicFactory factory = MechanicsManager.getMechanicFactory(mechanicID);
        return factory != null && factory.getMechanic(itemID) != null;
    }

    public static Map<File, Map<String, ItemBuilder>> getMap() {
        return registry.map();
    }

    public static Map<String, ItemBuilder> getEntriesAsMap() {
        return entryStream().collect(Collectors.toMap(Entry::getKey, Entry::getValue, (first, duplicate) -> first,
                LinkedHashMap::new));
    }

    public static Set<Entry<String, ItemBuilder>> getEntries() {
        return entryStream().collect(Collectors.toSet());
    }

    public static Collection<ItemBuilder> getItems() {
        return itemStream().toList();
    }

    @Deprecated
    public static Set<String> getSectionsNames() {
        return getNames();
    }

    public static Set<String> getNames() {
        return nameStream().collect(Collectors.toSet());
    }

    public static String[] nameArray() {
        return nameStream().toArray(String[]::new);
    }

    public static Stream<String> nameStream() {
        return entryStream().map(Entry::getKey);
    }

    public static Stream<ItemBuilder> itemStream() {
        return entryStream().map(Entry::getValue);
    }

    public static Stream<Entry<String, ItemBuilder>> entryStream() {
        return registry.map().values().stream().flatMap(map -> map.entrySet().stream());
    }

    public static String[] getItemNames() {
        RegistrySnapshot snapshot = registry;
        return snapshot.items().stream().filter(item -> {
            ItemBuilder builder = snapshot.itemById().get(item);
            return builder != null && builder.hasOraxenMeta() && !builder.getOraxenMeta().isExcludedFromCommands();
        }).toArray(String[]::new);
    }

    private record RegistrySnapshot(Map<File, Map<String, ItemBuilder>> map,
                                    Map<String, ItemBuilder> itemById,
                                    Set<String> items) {
        private static RegistrySnapshot empty() {
            return new RegistrySnapshot(Map.of(), Map.of(), Set.of());
        }
    }

}
