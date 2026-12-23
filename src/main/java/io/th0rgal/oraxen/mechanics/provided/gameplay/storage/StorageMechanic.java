package io.th0rgal.oraxen.mechanics.provided.gameplay.storage;

import com.jeff_media.morepersistentdatatypes.DataType;
import com.ticxo.modelengine.api.ModelEngineAPI;
import com.ticxo.modelengine.api.model.ActiveModel;
import com.ticxo.modelengine.api.model.ModeledEntity;
import dev.triumphteam.gui.guis.Gui;
import dev.triumphteam.gui.guis.StorageGui;
import io.th0rgal.oraxen.OraxenPlugin;
import io.th0rgal.oraxen.api.OraxenBlocks;
import io.th0rgal.oraxen.api.OraxenFurniture;
import io.th0rgal.oraxen.api.OraxenItems;
import io.th0rgal.oraxen.items.ItemBuilder;
import io.th0rgal.oraxen.mechanics.Mechanic;
import io.th0rgal.oraxen.mechanics.provided.gameplay.furniture.FurnitureMechanic;
import io.th0rgal.oraxen.utils.AdventureUtils;
import io.th0rgal.oraxen.utils.BlockHelpers;
import io.th0rgal.oraxen.utils.ItemUtils;
import io.th0rgal.oraxen.utils.SchedulerUtil;
import io.th0rgal.oraxen.utils.logs.Logs;
import net.kyori.adventure.sound.Sound;
import org.apache.commons.lang3.StringUtils;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.block.Block;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Entity;
import org.bukkit.entity.HumanEntity;
import org.bukkit.entity.ItemFrame;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataContainer;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

public class StorageMechanic {

    // Use thread-safe collections for Folia compatibility (concurrent region thread access)
    // Private to enforce all access goes through lock-aware methods and prevent external dupe vectors
    private static final Set<Player> playerStorages = ConcurrentHashMap.newKeySet();
    private static final Map<Block, StorageGui> blockStorages = new ConcurrentHashMap<>();
    private static final Map<Entity, StorageGui> frameStorages = new ConcurrentHashMap<>();
    private static final Set<Block> lockedBlockStorages = ConcurrentHashMap.newKeySet();
    private static final Map<Block, ItemStack[]> pendingBlockContents = new ConcurrentHashMap<>();
    private static final Map<Block, ItemStack[]> pendingBlockOverflow = new ConcurrentHashMap<>();
    private static final Set<UUID> lockedEntityStorages = ConcurrentHashMap.newKeySet();
    private static final Map<UUID, ItemStack[]> pendingEntityContents = new ConcurrentHashMap<>();
    private static final Map<UUID, ItemStack[]> pendingEntityOverflow = new ConcurrentHashMap<>();
    private static final Map<UUID, ItemStack[]> pendingPersonalOverflow = new ConcurrentHashMap<>();
    public static final NamespacedKey STORAGE_KEY = new NamespacedKey(OraxenPlugin.get(), "storage");
    public static final NamespacedKey PERSONAL_STORAGE_KEY = new NamespacedKey(OraxenPlugin.get(), "personal_storage");
    private final int rows;
    private final String title;
    private final StorageType type;
    private final String openSound;
    private final String closeSound;
    private final String openAnimation;
    private final String closeAnimation;
    private final float volume;
    private final float pitch;

    public static void clearRuntimeCaches() {
        // Reload may run on any command thread; block PDC lives in the chunk and
        // furniture entities belong to their region, so hop to the owning
        // region/entity thread before persisting (Folia thread-checks both).
        for (Map.Entry<Block, StorageGui> entry : blockStorages.entrySet()) {
            Block block = entry.getKey();
            StorageGui gui = entry.getValue();
            if (block == null || gui == null) continue;
            ItemStack[] overflow = pendingBlockOverflow.remove(block);
            SchedulerUtil.runAtLocation(block.getLocation(), () -> {
                ItemStack[] items = mergeOverflow(snapshotContents(gui), overflow);
                // Clear immediately after the snapshot so viewers cannot extract
                // already-persisted items before the deferred close (dupe).
                gui.getInventory().clear();
                BlockHelpers.getPDC(block).set(STORAGE_KEY, DataType.ITEM_STACK_ARRAY, items);
                closeAllViewers(gui);
            });
        }
        for (Map.Entry<Entity, StorageGui> entry : frameStorages.entrySet()) {
            Entity entity = entry.getKey();
            StorageGui gui = entry.getValue();
            if (entity == null || gui == null) continue;
            ItemStack[] overflow = pendingEntityOverflow.remove(entity.getUniqueId());
            SchedulerUtil.runForEntity(entity, () -> {
                ItemStack[] items = mergeOverflow(snapshotContents(gui), overflow);
                gui.getInventory().clear();
                persistEntityStorage(entity, items);
                closeAllViewers(gui);
            }, () -> {
            });
        }
        for (Player player : playerStorages) {
            persistPersonalStorage(player);
        }
        blockStorages.clear();
        frameStorages.clear();
        playerStorages.clear();
        lockedBlockStorages.clear();
        pendingBlockContents.clear();
        pendingBlockOverflow.clear();
        lockedEntityStorages.clear();
        pendingEntityContents.clear();
        pendingEntityOverflow.clear();
        pendingPersonalOverflow.clear();
    }

    private static void persistEntityStorage(@Nullable Entity entity, ItemStack[] items) {
        if (entity == null) return;
        FurnitureMechanic mechanic = OraxenFurniture.getFurnitureMechanic(entity);
        boolean shulker = mechanic != null && mechanic.getStorage() != null && mechanic.getStorage().isShulker();
        persistEntityStorage(entity, items, shulker);
    }

    private static void persistEntityStorage(@Nullable Entity entity, ItemStack[] items, boolean shulker) {
        if (entity == null) return;

        entity.getPersistentDataContainer().set(STORAGE_KEY, DataType.ITEM_STACK_ARRAY, items);

        ItemStack furnitureItem = FurnitureMechanic.getFurnitureItem(entity);
        if (furnitureItem == null) return;

        ItemMeta itemMeta = furnitureItem.getItemMeta();
        if (itemMeta == null) return;

        PersistentDataContainer itemPdc = itemMeta.getPersistentDataContainer();
        if (!shulker && !itemPdc.has(STORAGE_KEY, DataType.ITEM_STACK_ARRAY)) return;

        itemPdc.set(STORAGE_KEY, DataType.ITEM_STACK_ARRAY, items);
        furnitureItem.setItemMeta(itemMeta);
        FurnitureMechanic.setFurnitureItem(entity, furnitureItem);
    }

    private static void persistPersonalStorage(@Nullable Player player) {
        if (player == null || !player.isOnline()) return;

        ItemStack[] overflow = pendingPersonalOverflow.remove(player.getUniqueId());
        SchedulerUtil.runForEntity(player, () -> {
            ItemStack[] items = mergeOverflow(player.getOpenInventory().getTopInventory().getContents(), overflow);
            player.getPersistentDataContainer().set(PERSONAL_STORAGE_KEY, DataType.ITEM_STACK_ARRAY, items);
        }, () -> {
        });
    }

    private static ItemStack[] resolveBlockStorageItems(@NotNull Block block, @Nullable StorageGui gui) {
        PersistentDataContainer pdc = BlockHelpers.getPDC(block);
        if (blockStorages.containsKey(block) && gui != null) {
            return mergeOverflow(gui.getInventory().getContents(), pendingBlockOverflow.get(block));
        }
        return pdc.getOrDefault(STORAGE_KEY, DataType.ITEM_STACK_ARRAY, new ItemStack[]{});
    }

    private ItemStack[] resolveEntityStorageItems(@NotNull Entity baseEntity, @Nullable StorageGui gui) {
        UUID entityId = baseEntity.getUniqueId();
        if (frameStorages.containsKey(baseEntity) && gui != null) {
            return mergeOverflow(gui.getInventory().getContents(), pendingEntityOverflow.get(entityId));
        }
        ItemStack[] pending = pendingEntityContents.get(entityId);
        if (pending != null) return mergeOverflow(pending, pendingEntityOverflow.get(entityId));

        PersistentDataContainer pdc = baseEntity.getPersistentDataContainer();
        if (isShulker()) {
            ItemStack furnitureItem = FurnitureMechanic.getFurnitureItem(baseEntity);
            if (furnitureItem != null && furnitureItem.getItemMeta() != null) {
                PersistentDataContainer shulkerPdc = furnitureItem.getItemMeta().getPersistentDataContainer();
                if (shulkerPdc.has(STORAGE_KEY, DataType.ITEM_STACK_ARRAY)) {
                    return shulkerPdc.getOrDefault(STORAGE_KEY, DataType.ITEM_STACK_ARRAY, new ItemStack[]{});
                }
            }
        }
        return pdc.getOrDefault(STORAGE_KEY, DataType.ITEM_STACK_ARRAY, new ItemStack[]{});
    }

    private static boolean hasNonAirItems(@Nullable ItemStack[] items, int startIndex) {
        if (items == null) return false;
        for (int i = Math.max(0, startIndex); i < items.length; i++) {
            ItemStack item = items[i];
            if (item != null && !item.getType().isAir()) return true;
        }
        return false;
    }

    public static ItemStack[] mergeOverflow(@NotNull ItemStack[] contents, @Nullable ItemStack[] overflow) {
        if (overflow == null || overflow.length == 0) return contents;
        ItemStack[] merged = Arrays.copyOf(contents, contents.length + overflow.length);
        System.arraycopy(overflow, 0, merged, contents.length, overflow.length);
        return merged;
    }

    public static boolean dropOverflowItems(@Nullable Location dropLocation, @NotNull ItemStack[] overflow) {
        if (dropLocation == null || !dropLocation.isWorldLoaded() || !Bukkit.isOwnedByCurrentRegion(dropLocation)) {
            return false;
        }
        for (int i = 0; i < overflow.length; i++) {
            ItemStack item = overflow[i];
            if (item != null && !item.getType().isAir()) {
                dropLocation.getWorld().dropItemNaturally(dropLocation, item);
                overflow[i] = null;
            }
        }
        return true;
    }

    public static ItemStack[] clampContents(ItemStack[] contents, int maxSlots, @Nullable Location dropLocation) {
        return clampContents(contents, maxSlots, dropLocation, null);
    }

    public static ItemStack[] clampContents(ItemStack[] contents, int maxSlots, @Nullable Location dropLocation,
                                            @Nullable Consumer<ItemStack[]> deferredOverflowHandler) {
        if (contents == null || maxSlots < 0 || contents.length <= maxSlots) return contents;
        if (!hasNonAirItems(contents, maxSlots)) {
            return Arrays.copyOf(contents, maxSlots);
        }
        ItemStack[] overflow = Arrays.copyOfRange(contents, maxSlots, contents.length);
        if (dropOverflowItems(dropLocation, overflow)) {
            return Arrays.copyOf(contents, maxSlots);
        }
        if (deferredOverflowHandler != null) {
            deferredOverflowHandler.accept(overflow);
            return Arrays.copyOf(contents, maxSlots);
        }
        return contents;
    }

    private static boolean canScheduleTask() {
        OraxenPlugin plugin = OraxenPlugin.get();
        return plugin != null && plugin.isEnabled();
    }

    private static void trimBlockStorageOverflow(@NotNull Block block, int maxSlots) {
        PersistentDataContainer pdc = BlockHelpers.getPDC(block);
        if (pdc.has(STORAGE_KEY, DataType.ITEM_STACK_ARRAY)) {
            ItemStack[] current = pdc.get(STORAGE_KEY, DataType.ITEM_STACK_ARRAY);
            if (current != null && current.length > maxSlots) {
                pdc.set(STORAGE_KEY, DataType.ITEM_STACK_ARRAY, Arrays.copyOf(current, maxSlots));
            }
        }
        pendingBlockContents.computeIfPresent(block, (b, pending) ->
                pending.length > maxSlots ? Arrays.copyOf(pending, maxSlots) : pending);
    }

    private static void scheduleBlockOverflowDrop(@NotNull Block block, @NotNull Location location,
                                                  int maxSlots, @NotNull ItemStack[] overflow) {
        if (pendingBlockOverflow.putIfAbsent(block, overflow) != null) return;
        if (!location.isWorldLoaded() || !canScheduleTask()) return;
        SchedulerUtil.runAtLocation(location, () -> {
            if (isBlockStorageLocked(block)) return;
            ItemStack[] pendingOverflow = pendingBlockOverflow.get(block);
            if (pendingOverflow == null) return;
            if (!dropOverflowItems(location, pendingOverflow)) return;
            if (!pendingBlockOverflow.remove(block, pendingOverflow)) return;
            trimBlockStorageOverflow(block, maxSlots);
        });
    }

    private static void trimEntityStorageOverflow(@NotNull Entity baseEntity, boolean shulker, int maxSlots) {
        PersistentDataContainer pdc = baseEntity.getPersistentDataContainer();
        if (pdc.has(STORAGE_KEY, DataType.ITEM_STACK_ARRAY)) {
            ItemStack[] current = pdc.get(STORAGE_KEY, DataType.ITEM_STACK_ARRAY);
            if (current != null && current.length > maxSlots) {
                pdc.set(STORAGE_KEY, DataType.ITEM_STACK_ARRAY, Arrays.copyOf(current, maxSlots));
            }
        }
        if (shulker) {
            ItemStack furnitureItem = FurnitureMechanic.getFurnitureItem(baseEntity);
            if (furnitureItem != null && furnitureItem.getItemMeta() != null) {
                ItemMeta meta = furnitureItem.getItemMeta();
                PersistentDataContainer itemPdc = meta.getPersistentDataContainer();
                if (itemPdc.has(STORAGE_KEY, DataType.ITEM_STACK_ARRAY)) {
                    ItemStack[] current = itemPdc.get(STORAGE_KEY, DataType.ITEM_STACK_ARRAY);
                    if (current != null && current.length > maxSlots) {
                        itemPdc.set(STORAGE_KEY, DataType.ITEM_STACK_ARRAY, Arrays.copyOf(current, maxSlots));
                        furnitureItem.setItemMeta(meta);
                        FurnitureMechanic.setFurnitureItem(baseEntity, furnitureItem);
                    }
                }
            }
        }
        pendingEntityContents.computeIfPresent(baseEntity.getUniqueId(), (id, pending) ->
                pending.length > maxSlots ? Arrays.copyOf(pending, maxSlots) : pending);
    }

    private static void scheduleEntityOverflowDrop(@NotNull Entity baseEntity, boolean shulker,
                                                   int maxSlots, @NotNull ItemStack[] overflow) {
        UUID entityId = baseEntity.getUniqueId();
        if (pendingEntityOverflow.putIfAbsent(entityId, overflow) != null) return;
        Location fallbackLocation = baseEntity.getLocation();
        if (!canScheduleTask()) return;
        SchedulerUtil.runForEntity(baseEntity, () -> {
            if (isEntityStorageLocked(baseEntity)) return;
            ItemStack[] pendingOverflow = pendingEntityOverflow.get(entityId);
            if (pendingOverflow == null) return;
            if (!dropOverflowItems(baseEntity.getLocation(), pendingOverflow)) return;
            if (!pendingEntityOverflow.remove(entityId, pendingOverflow)) return;
            trimEntityStorageOverflow(baseEntity, shulker, maxSlots);
        }, () -> {
            if (isEntityStorageLocked(baseEntity)) return;
            ItemStack[] pendingOverflow = pendingEntityOverflow.remove(entityId);
            if (pendingOverflow == null || !fallbackLocation.isWorldLoaded() || !canScheduleTask()) return;
            SchedulerUtil.runAtLocation(fallbackLocation, () -> dropOverflowItems(fallbackLocation, pendingOverflow));
        });
    }

    private static void trimPersonalStorageOverflow(@NotNull Player player, int maxSlots) {
        PersistentDataContainer pdc = player.getPersistentDataContainer();
        if (!pdc.has(PERSONAL_STORAGE_KEY, DataType.ITEM_STACK_ARRAY)) return;
        ItemStack[] current = pdc.get(PERSONAL_STORAGE_KEY, DataType.ITEM_STACK_ARRAY);
        if (current != null && current.length > maxSlots) {
            pdc.set(PERSONAL_STORAGE_KEY, DataType.ITEM_STACK_ARRAY, Arrays.copyOf(current, maxSlots));
        }
    }

    private static void schedulePersonalOverflowDrop(@NotNull Player player, int maxSlots, @NotNull ItemStack[] overflow) {
        UUID playerId = player.getUniqueId();
        if (pendingPersonalOverflow.putIfAbsent(playerId, overflow) != null) return;
        if (!canScheduleTask()) return;
        SchedulerUtil.runForEntity(player, () -> {
            ItemStack[] pendingOverflow = pendingPersonalOverflow.get(playerId);
            if (pendingOverflow == null) return;
            if (!dropOverflowItems(player.getLocation(), pendingOverflow)) return;
            if (!pendingPersonalOverflow.remove(playerId, pendingOverflow)) return;
            trimPersonalStorageOverflow(player, maxSlots);
        }, () -> {
        });
    }

    private static void closeAllViewers(@Nullable StorageGui gui) {
        if (gui == null) return;
        HumanEntity[] viewers = gui.getInventory().getViewers().toArray(new HumanEntity[0]);
        for (HumanEntity viewer : viewers) {
            SchedulerUtil.runForEntityLater(viewer, 1L, () -> gui.close(viewer), () -> {
            });
        }
    }

    private static boolean isBlockStorageLocked(@Nullable Block block) {
        return block != null && lockedBlockStorages.contains(block);
    }

    private static boolean isEntityStorageLocked(@Nullable Entity entity) {
        return entity != null && lockedEntityStorages.contains(entity.getUniqueId());
    }

    private static boolean canPersistBlockStorage(@NotNull Block block, @Nullable StorageGui gui) {
        return gui != null && blockStorages.get(block) == gui && !isBlockStorageLocked(block);
    }

    private static boolean canPersistEntityStorage(@NotNull Entity entity, @Nullable StorageGui gui) {
        return gui != null && frameStorages.get(entity) == gui && !isEntityStorageLocked(entity);
    }

    private static ItemStack[] snapshotContents(@NotNull StorageGui gui) {
        return Arrays.copyOf(gui.getInventory().getContents(), gui.getInventory().getSize());
    }

    private static void closeGuiViewers(@Nullable StorageGui gui) {
        if (gui == null) return;
        // Clear the inventory immediately after snapshot to prevent dupe exploits.
        // Without this, viewers could extract items between snapshot and async close.
        gui.getInventory().clear();
        HumanEntity[] viewers = gui.getInventory().getViewers().toArray(new HumanEntity[0]);
        for (HumanEntity viewer : viewers) {
            SchedulerUtil.runForEntity(viewer, () -> gui.close(viewer), () -> {});
        }
    }

    public StorageMechanic(ConfigurationSection section) {
        int configuredRows = section.getInt("rows", 6);
        rows = configuredRows >= 1 && configuredRows <= 6 ? configuredRows : 1;
        title = section.getString("title", "Storage");
        type = parseType(section);
        openSound = section.getString("open_sound", "minecraft:block.chest.open");
        closeSound = section.getString("close_sound", "minecraft:block.chest.close");
        openAnimation = section.getString("open_animation", null);
        closeAnimation = section.getString("close_animation", null);
        volume = (float) section.getDouble("volume", 0.5);
        pitch = (float) section.getDouble("pitch", 0.95f);
    }

    private static StorageType parseType(ConfigurationSection section) {
        String value = section.getString("type", "STORAGE");
        try {
            return StorageType.valueOf(value.toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            Logs.logWarning("Invalid storage type " + value + " in " + section.getCurrentPath() + ", using STORAGE");
            Logs.logWarning("Valid types are: " + StringUtils.join(StorageType.values(), ", "));
            return StorageType.STORAGE;
        }
    }

    public enum StorageType {
        STORAGE, PERSONAL, ENDERCHEST, DISPOSAL, SHULKER
    }

    public void openPersonalStorage(Player player, Location location, @Nullable Entity baseEntity) {
        if (type != StorageType.PERSONAL) return;
        StorageGui storageGui = createPersonalGui(player, baseEntity);
        storageGui.open(player);
        if (baseEntity != null)
            playOpenAnimation(baseEntity, openAnimation);
        if (hasOpenSound() && location.isWorldLoaded())
            AdventureUtils.playSound(location, openSound, Sound.Source.MASTER, volume, pitch);
    }

    public void openDisposal(Player player, Location location, @Nullable Entity baseEntity) {
        if (type != StorageType.DISPOSAL) return;
        StorageGui storageGui = createDisposalGui(location, baseEntity);
        storageGui.open(player);
        if (baseEntity != null)
            playOpenAnimation(baseEntity, openAnimation);
        if (hasOpenSound() && location.isWorldLoaded())
            AdventureUtils.playSound(location, openSound, Sound.Source.MASTER, volume, pitch);
    }

    public void openStorage(Block block, Player player) {
        Material blockType = block.getType();
        if (blockType != Material.NOTE_BLOCK && blockType != Material.TRIPWIRE && blockType != Material.CHORUS_PLANT) return;
        if (isBlockStorageLocked(block)) return;
        StorageGui storageGui = blockStorages.computeIfAbsent(block, b -> createGui(b, null));
        if (storageGui == null) return;
        storageGui.open(player);
        if (hasOpenSound() && block.getLocation().isWorldLoaded())
            AdventureUtils.playSound(block.getLocation(), openSound, Sound.Source.MASTER, volume, pitch);
    }

    public void openStorage(Entity baseEntity, Player player) {
        if (isEntityStorageLocked(baseEntity)) return;
        StorageGui storageGui = frameStorages.computeIfAbsent(baseEntity, this::createGui);
        if (storageGui == null) return;
        storageGui.open(player);
        playOpenAnimation(baseEntity, openAnimation);
        if (hasOpenSound() && baseEntity.getLocation().isWorldLoaded())
            AdventureUtils.playSound(baseEntity.getLocation(), openSound, Sound.Source.MASTER, volume, pitch);
    }

    private void playOpenAnimation(Entity baseEntity, String animation) {
        if (baseEntity == null || animation == null) return;
        PersistentDataContainer pdc = baseEntity.getPersistentDataContainer();
        if (pdc.has(FurnitureMechanic.MODELENGINE_KEY, DataType.UUID)) {
            UUID uuid = pdc.get(FurnitureMechanic.MODELENGINE_KEY, DataType.UUID);
            if (uuid != null) {
                ModeledEntity modelEntity = ModelEngineAPI.getModeledEntity(uuid);
                if (modelEntity != null) {
                    for (ActiveModel model : modelEntity.getModels().values()) {
                        model.getAnimationHandler().forceStopAllAnimations();
                        model.getAnimationHandler().playAnimation(animation, 0, 0, 1, true);
                    }
                }
            }
        }
    }

    /**
     * Moves the contents a shulker item carries into the block it was placed as.
     *
     * @param block The placed storage block
     * @param item  The item the block was placed from
     */
    public void loadStorageContent(Block block, @Nullable ItemStack item) {
        loadStorageContent(BlockHelpers.getPDC(block), item);
    }

    /**
     * Moves the contents a shulker item carries into the given container, for example a falling block.
     *
     * @param pdc  The container that holds the storage contents
     * @param item The item the block was placed from
     */
    public void loadStorageContent(PersistentDataContainer pdc, @Nullable ItemStack item) {
        ItemMeta itemMeta = isShulker() && item != null ? item.getItemMeta() : null;
        if (itemMeta == null) return;
        ItemStack[] items = itemMeta.getPersistentDataContainer().get(STORAGE_KEY, DataType.ITEM_STACK_ARRAY);
        if (items != null) pdc.set(STORAGE_KEY, DataType.ITEM_STACK_ARRAY, items);
    }

    public void dropStorageContent(Block block) {
        Mechanic mechanic = OraxenBlocks.getOraxenBlock(block.getLocation());
        dropStorageContent(block, mechanic != null ? mechanic.getItemID() : null);
    }

    /**
     * Drops the contents of a block storage. A shulker storage that holds items drops its item with the contents instead.
     *
     * @param block  The storage block
     * @param itemId The item a shulker storage drops, can be null
     * @return True if a shulker item holding the contents was dropped
     */
    public boolean dropStorageContent(Block block, @Nullable String itemId) {
        if (!lockedBlockStorages.add(block)) return false;
        try {
            StorageGui gui = blockStorages.remove(block);
            ItemStack[] pending = pendingBlockContents.remove(block);
            ItemStack[] pendingOverflow = pendingBlockOverflow.remove(block);
            PersistentDataContainer pdc = BlockHelpers.getPDC(block);
            ItemStack[] baseItems = gui != null ? snapshotContents(gui)
                    : pending != null ? pending : resolveBlockStorageItems(block, null);
            ItemStack[] items = (gui != null || pending != null || (pendingOverflow != null && baseItems.length <= rows * 9))
                    ? mergeOverflow(baseItems, pendingOverflow)
                    : baseItems;
            pdc.set(STORAGE_KEY, DataType.ITEM_STACK_ARRAY, items);
            closeGuiViewers(gui);

            boolean droppedShulker = false;
            if (isShulker()) {
                boolean hasContents = Arrays.stream(items).anyMatch(item -> item != null && !item.getType().isAir());
                ItemBuilder shulkerBuilder = itemId != null && hasContents ? OraxenItems.getItemById(itemId) : null;
                if (shulkerBuilder != null) {
                    ItemStack shulker = shulkerBuilder.build();
                    ItemUtils.editItemMeta(shulker, shulkerMeta ->
                            shulkerMeta.getPersistentDataContainer().set(STORAGE_KEY, DataType.ITEM_STACK_ARRAY, items));
                    block.getWorld().dropItemNaturally(block.getLocation(), shulker);
                    droppedShulker = true;
                }
            } else for (ItemStack item : items) {
                if (item == null) continue;
                block.getWorld().dropItemNaturally(block.getLocation(), item);
            }
            pdc.remove(STORAGE_KEY);
            return droppedShulker;
        } finally {
            // blockStorages.remove() already called at start of try block
            lockedBlockStorages.remove(block);
        }
    }

    public boolean dropStorageContent(FurnitureMechanic mechanic, Entity baseEntity) {
        UUID entityId = baseEntity.getUniqueId();
        if (!lockedEntityStorages.add(entityId)) return false;
        try {
            StorageGui gui = frameStorages.remove(baseEntity);
            ItemStack[] pending = pendingEntityContents.remove(entityId);
            ItemStack[] pendingOverflow = pendingEntityOverflow.remove(entityId);
            PersistentDataContainer pdc = baseEntity.getPersistentDataContainer();
            ItemStack[] baseItems = gui != null ? snapshotContents(gui)
                    : pending != null ? pending : resolveEntityStorageItems(baseEntity, null);
            ItemStack[] items = (gui != null || pending != null || (pendingOverflow != null && baseItems.length <= rows * 9))
                    ? mergeOverflow(baseItems, pendingOverflow)
                    : baseItems;
            pdc.set(STORAGE_KEY, DataType.ITEM_STACK_ARRAY, items);

            closeGuiViewers(gui);

            boolean droppedShulker = false;
            if (isShulker()) {
                boolean hasContents = Arrays.stream(items).anyMatch(item -> item != null && !item.getType().isAir());
                ItemStack shulker = hasContents ? FurnitureMechanic.getFurnitureItem(baseEntity) : null;
                if (shulker != null) {
                    ItemBuilder defaultBuilder = OraxenItems.getItemById(mechanic.getItemID());
                    ItemStack defaultItem = defaultBuilder != null ? defaultBuilder.build() : null;
                    ItemMeta shulkerMeta = shulker.getItemMeta();
                    if (shulkerMeta != null) {
                        shulkerMeta.getPersistentDataContainer().set(STORAGE_KEY, DataType.ITEM_STACK_ARRAY, items);
                        ItemMeta defaultMeta = defaultItem != null ? defaultItem.getItemMeta() : null;
                        ItemUtils.setDisplayName(shulkerMeta,
                                defaultMeta != null ? ItemUtils.getDisplayName(defaultMeta) : null);
                        shulker.setItemMeta(shulkerMeta);
                    }
                    baseEntity.getWorld().dropItemNaturally(baseEntity.getLocation(), shulker);
                    droppedShulker = true;
                }
            } else for (ItemStack item : items) {
                if (item == null) continue;
                baseEntity.getWorld().dropItemNaturally(baseEntity.getLocation(), item);
            }

            pdc.remove(STORAGE_KEY);
            return droppedShulker;
        } finally {
            // frameStorages.remove() already called at start of try block
            lockedEntityStorages.remove(entityId);
        }
    }

    public int getRows() {
        return rows;
    }

    public String getTitle() {
        return title;
    }

    public StorageType getStorageType() {
        return type;
    }

    public boolean isStorage() {
        return type == StorageType.STORAGE;
    }

    public boolean isPersonal() {
        return type == StorageType.PERSONAL;
    }

    public boolean isEnderchest() {
        return type == StorageType.ENDERCHEST;
    }

    public boolean isDisposal() {
        return type == StorageType.DISPOSAL;
    }

    public boolean isShulker() {
        return type == StorageType.SHULKER;
    }

    public boolean hasOpenSound() {
        return openSound != null;
    }

    public String getOpenSound() {
        return openSound;
    }

    /**
     * Gets the stored items for an entity-based furniture storage without requiring player interaction.
     * Reads directly from the entity's PersistentDataContainer.
     *
     * @param baseEntity The furniture base entity
     * @return The stored items, or an empty array if no items are stored
     */
    public ItemStack[] getStorageContents(Entity baseEntity) {
        StorageGui gui = frameStorages.get(baseEntity);
        if (gui != null) {
            return mergeOverflow(gui.getInventory().getContents(), pendingEntityOverflow.get(baseEntity.getUniqueId()));
        }
        PersistentDataContainer pdc = baseEntity.getPersistentDataContainer();
        if (pdc.has(STORAGE_KEY, DataType.ITEM_STACK_ARRAY)) {
            return pdc.getOrDefault(STORAGE_KEY, DataType.ITEM_STACK_ARRAY, new ItemStack[]{});
        }
        if (isShulker()) {
            ItemStack furnitureItem = FurnitureMechanic.getFurnitureItem(baseEntity);
            if (furnitureItem != null) {
                ItemMeta itemMeta = furnitureItem.getItemMeta();
                if (itemMeta != null) {
                    PersistentDataContainer shulkerPDC = itemMeta.getPersistentDataContainer();
                    return shulkerPDC.getOrDefault(STORAGE_KEY, DataType.ITEM_STACK_ARRAY, new ItemStack[]{});
                }
            }
        }
        return pdc.getOrDefault(STORAGE_KEY, DataType.ITEM_STACK_ARRAY, new ItemStack[]{});
    }

    /**
     * Gets the stored items for a block-based storage without requiring player interaction.
     * Reads directly from the block's PersistentDataContainer.
     *
     * @param block The storage block
     * @return The stored items, or an empty array if no items are stored
     */
    public ItemStack[] getStorageContents(Block block) {
        StorageGui gui = blockStorages.get(block);
        if (gui != null) {
            return mergeOverflow(gui.getInventory().getContents(), pendingBlockOverflow.get(block));
        }
        PersistentDataContainer pdc = BlockHelpers.getPDC(block);
        return pdc.getOrDefault(STORAGE_KEY, DataType.ITEM_STACK_ARRAY, new ItemStack[]{});
    }

    public boolean hasCloseSound() {
        return closeSound != null;
    }

    public String getCloseSound() {
        return closeSound;
    }

    public float getPitch() {
        return pitch;
    }

    public float getVolume() {
        return volume;
    }

    private StorageGui createDisposalGui(Location location, @Nullable Entity baseEntity) {
        StorageGui gui = Gui.storage().title(AdventureUtils.MINI_MESSAGE.deserialize(title)).rows(rows).create();

        gui.setOpenGuiAction(event -> {
            gui.getInventory().clear();
        });

        gui.setCloseGuiAction(event -> {
            gui.getInventory().clear();
            if (hasCloseSound() && location.isWorldLoaded())
                AdventureUtils.playSound(location, closeSound, Sound.Source.MASTER, volume, pitch);
            if (baseEntity != null) playOpenAnimation(baseEntity, closeAnimation);
        });
        return gui;
    }

    private StorageGui createPersonalGui(Player player, @Nullable Entity baseEntity) {
        PersistentDataContainer storagePDC = player.getPersistentDataContainer();
        UUID playerId = player.getUniqueId();
        int maxSlots = rows * 9;
        StorageGui gui = Gui.storage().title(AdventureUtils.MINI_MESSAGE.deserialize(title)).rows(rows).create();

        // Slight delay to catch stacks sometimes moving too fast
        gui.setDefaultClickAction(event -> {
            if (event.getCursor() != null && event.getCursor().getType() != Material.AIR || event.getCurrentItem() != null) {
                SchedulerUtil.runForEntityLater(player, 3L, () -> {
                    if (!gui.getInventory().getViewers().contains(player)) return;
                    ItemStack[] items = mergeOverflow(snapshotContents(gui), pendingPersonalOverflow.get(playerId));
                    storagePDC.set(PERSONAL_STORAGE_KEY, DataType.ITEM_STACK_ARRAY, items);
                }, () -> {});
            }
        });

        gui.setOpenGuiAction(event -> {
            playerStorages.add(player);
            if (storagePDC.has(PERSONAL_STORAGE_KEY, DataType.ITEM_STACK_ARRAY)) {
                ItemStack[] contents = Objects.requireNonNull(storagePDC.get(PERSONAL_STORAGE_KEY, DataType.ITEM_STACK_ARRAY));
                ItemStack[] clamped = clampContents(contents, maxSlots, player.getLocation(),
                        overflow -> schedulePersonalOverflowDrop(player, maxSlots, overflow));
                if (contents.length > maxSlots && !pendingPersonalOverflow.containsKey(playerId)
                        && Bukkit.isOwnedByCurrentRegion(player)) {
                    storagePDC.set(PERSONAL_STORAGE_KEY, DataType.ITEM_STACK_ARRAY, clamped);
                }
                gui.getInventory().setContents(clamped);
            }
        });

        gui.setCloseGuiAction(event -> {
            playerStorages.remove(player);
            ItemStack[] items = mergeOverflow(snapshotContents(gui), pendingPersonalOverflow.get(playerId));
            storagePDC.set(PERSONAL_STORAGE_KEY, DataType.ITEM_STACK_ARRAY, items);
            if (hasCloseSound() && player.getLocation().isWorldLoaded())
                AdventureUtils.playSound(player.getLocation(), closeSound, Sound.Source.MASTER, volume, pitch);
            if (baseEntity != null) playOpenAnimation(baseEntity, closeAnimation);
        });

        return gui;
    }

    private StorageGui createGui(Block block, @Nullable ItemFrame frame) {
        Location location = block.getLocation();
        PersistentDataContainer storagePDC = BlockHelpers.getPDC(block);
        int maxSlots = rows * 9;
        StorageGui gui = Gui.storage().title(AdventureUtils.MINI_MESSAGE.deserialize(title)).rows(rows).create();

        // Slight delay to catch stacks sometimes moving too fast
        gui.setDefaultClickAction(event -> {
            if (event.getCursor() != null && event.getCursor().getType() != Material.AIR || event.getCurrentItem() != null) {
                SchedulerUtil.runAtLocationLater(location, 3L, () ->
                        {
                            if (!canPersistBlockStorage(block, gui)) return;
                            ItemStack[] items = mergeOverflow(snapshotContents(gui), pendingBlockOverflow.get(block));
                            storagePDC.set(STORAGE_KEY, DataType.ITEM_STACK_ARRAY, items);
                        });
            }
        });
        gui.setOpenGuiAction(event -> {
            if (isBlockStorageLocked(block)) return;
            if (gui.getInventory().getViewers().size() > 1) return;
            ItemStack[] pending = pendingBlockContents.get(block);
            ItemStack[] contents = pending != null ? pending
                    : storagePDC.has(STORAGE_KEY, DataType.ITEM_STACK_ARRAY)
                    ? storagePDC.getOrDefault(STORAGE_KEY, DataType.ITEM_STACK_ARRAY, new ItemStack[]{})
                    : null;
            if (contents == null) return;
            ItemStack[] clamped = clampContents(contents, maxSlots, location,
                    overflow -> scheduleBlockOverflowDrop(block, location, maxSlots, overflow));
            if (contents.length > maxSlots && !pendingBlockOverflow.containsKey(block)
                    && location.isWorldLoaded() && Bukkit.isOwnedByCurrentRegion(location)) {
                trimBlockStorageOverflow(block, maxSlots);
            }
            gui.getInventory().setContents(clamped);
        });

        gui.setCloseGuiAction(event -> {
            ItemStack[] contents = snapshotContents(gui);
            Runnable persist = () -> {
                if (!canPersistBlockStorage(block, gui)) return;
                ItemStack[] items = mergeOverflow(contents, pendingBlockOverflow.get(block));
                storagePDC.set(STORAGE_KEY, DataType.ITEM_STACK_ARRAY, items);
                if (hasCloseSound() && block.getLocation().isChunkLoaded())
                    AdventureUtils.playSound(location, closeSound, Sound.Source.MASTER, volume, pitch);
                if (frame != null) playOpenAnimation(frame, closeAnimation);
            };
            if (Bukkit.isOwnedByCurrentRegion(location)) {
                // This write is the newest, so an older snapshot from another region must not win later
                pendingBlockContents.remove(block);
                persist.run();
                return;
            }
            // The viewer closed from another region (teleport, quit) and the chunk PDC belongs to the block's region.
            // Reopening before the write lands must use this snapshot, not the older PDC contents.
            pendingBlockContents.put(block, contents);
            SchedulerUtil.runAtLocation(location, () -> {
                // Skip the write if a newer close already replaced or persisted this snapshot
                if (pendingBlockContents.remove(block, contents)) persist.run();
            });
        });

        return gui;
    }

    private void persistEntityStorageLater(Entity baseEntity, StorageGui gui) {
        SchedulerUtil.runForEntityLater(baseEntity, 3L, () -> {
            if (!canPersistEntityStorage(baseEntity, gui)) return;
            ItemStack[] items = mergeOverflow(snapshotContents(gui), pendingEntityOverflow.get(baseEntity.getUniqueId()));
            persistEntityStorage(baseEntity, items, isShulker());
        }, () -> {});
    }

    private void loadEntityStorageContents(StorageGui gui, Entity baseEntity, PersistentDataContainer storagePDC,
                                           boolean shulker) {
        if (isEntityStorageLocked(baseEntity)) return;
        if (gui.getInventory().getViewers().size() > 1) return;

        UUID entityId = baseEntity.getUniqueId();
        int maxSlots = rows * 9;
        ItemStack[] contents = pendingEntityContents.get(entityId);
        if (contents == null) {
            if (shulker) {
                ItemStack furnitureItem = FurnitureMechanic.getFurnitureItem(baseEntity);
                PersistentDataContainer shulkerPDC = furnitureItem != null && furnitureItem.getItemMeta() != null
                        ? furnitureItem.getItemMeta().getPersistentDataContainer() : null;
                if (shulkerPDC != null && shulkerPDC.has(STORAGE_KEY, DataType.ITEM_STACK_ARRAY)) {
                    contents = shulkerPDC.getOrDefault(STORAGE_KEY, DataType.ITEM_STACK_ARRAY, new ItemStack[]{});
                }
            }
            if (contents == null) {
                contents = storagePDC.getOrDefault(STORAGE_KEY, DataType.ITEM_STACK_ARRAY, new ItemStack[]{});
            }
        }
        ItemStack[] clamped = clampContents(contents, maxSlots, baseEntity.getLocation(),
                overflow -> scheduleEntityOverflowDrop(baseEntity, shulker, maxSlots, overflow));
        if (contents.length > maxSlots && !pendingEntityOverflow.containsKey(entityId)
                && Bukkit.isOwnedByCurrentRegion(baseEntity)) {
            trimEntityStorageOverflow(baseEntity, shulker, maxSlots);
        }
        gui.getInventory().setContents(clamped);
    }

    private void persistEntityStorageOnClose(StorageGui gui, Entity baseEntity, boolean shulker) {
        if (!canPersistEntityStorage(baseEntity, gui)) return;
        if (gui.getInventory().getViewers().size() > 1) return;

        ItemStack[] contents = snapshotContents(gui);
        UUID entityId = baseEntity.getUniqueId();
        Runnable persist = () -> {
            if (!canPersistEntityStorage(baseEntity, gui)) return;
            ItemStack[] items = mergeOverflow(contents, pendingEntityOverflow.get(entityId));
            persistEntityStorage(baseEntity, items, shulker);
            if (hasCloseSound() && baseEntity.getLocation().isChunkLoaded())
                AdventureUtils.playSound(baseEntity.getLocation(), closeSound, Sound.Source.MASTER, volume, pitch);
            playOpenAnimation(baseEntity, closeAnimation);
        };
        if (Bukkit.isOwnedByCurrentRegion(baseEntity)) {
            pendingEntityContents.remove(entityId);
            persist.run();
            return;
        }
        pendingEntityContents.put(entityId, contents);
        SchedulerUtil.runForEntity(baseEntity, () -> {
            if (pendingEntityContents.remove(entityId, contents)) persist.run();
        }, () -> pendingEntityContents.remove(entityId, contents));
    }

    private StorageGui createGui(Entity baseEntity) {
        ItemStack furnitureItem = FurnitureMechanic.getFurnitureItem(baseEntity);
        if (furnitureItem == null) return null;
        PersistentDataContainer storagePDC = baseEntity.getPersistentDataContainer();
        boolean shulker = isShulker();
        StorageGui gui = Gui.storage().title(AdventureUtils.MINI_MESSAGE.deserialize(title)).rows(rows).create();

        // Slight delay to catch stacks sometimes moving too fast
        gui.setDefaultClickAction(event -> {
            if (event.getCursor() != null && event.getCursor().getType() != Material.AIR || event.getCurrentItem() != null) {
                persistEntityStorageLater(baseEntity, gui);
            }
        });

        // If it's a shulker, get the itemstack array of the items pdc, otherwise use the frame pdc
        gui.setOpenGuiAction(event -> loadEntityStorageContents(gui, baseEntity, storagePDC, shulker));

        gui.setCloseGuiAction(event -> persistEntityStorageOnClose(gui, baseEntity, shulker));

        return gui;
    }
}
