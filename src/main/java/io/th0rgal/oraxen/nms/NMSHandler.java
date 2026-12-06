package io.th0rgal.oraxen.nms;

import io.th0rgal.oraxen.items.ItemBuilder;
import net.kyori.adventure.text.Component;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.Container;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public interface NMSHandler {

    default boolean supportsNativePacketHandling() {
        return false;
    }

    default boolean keepGhastStationary(org.bukkit.entity.Entity entity) {
        return false;
    }

    default void trackFurnitureHitbox(org.bukkit.entity.Entity entity) {
    }

    default void untrackFurnitureHitbox(org.bukkit.entity.Entity entity) {
    }

    default boolean showFurnitureBed(Player player, Location head, float feetYaw) {
        return false;
    }

    default void hideFurnitureBed(Player player) {
    }

    default void forgetFurnitureBed(int playerEntityId) {
    }

    default boolean scheduleFurnitureBedCleanup(Entity entity, Runnable cleanup, @Nullable Runnable retired) {
        return false;
    }

    default boolean advanceTimeWithoutEvent(World world, long amount) {
        return false;
    }

    default void formatInventoryTitles(boolean enabled) {
    }

    default void formatTitles(boolean enabled) {
    }

    default void hideScoreboardNumbers(boolean enabled) {
    }

    default void shutdown() {
    }

    boolean noteblockUpdatesDisabled();

    boolean tripwireUpdatesDisabled();

    boolean chorusPlantUpdatesDisabled();

    /**
     * Copies over all NBT-Tags from oldItem to newItem
     * Useful for plugins that might register their own NBT-Tags outside
     * the ItemStacks PersistentDataContainer
     *
     * @param oldItem The old ItemStack to copy the NBT-Tags from
     * @param newItem The new ItemStack to copy the NBT-Tags to
     * @return The new ItemStack with the copied NBT-Tags
     */
    ItemStack copyItemNBTTags(@NotNull ItemStack oldItem, @NotNull ItemStack newItem);

    /**
     * Corrects the BlockData of a placed block.
     * Mainly fired when placing a block against an OraxenNoteBlock due to vanilla
     * behaviour requiring Sneaking
     *
     * @param player    The player that placed the block
     * @param slot      The hand the player placed the block with
     * @param itemStack The ItemStack the player placed the block with
     * @return The corrected BlockData
     */
    @Nullable
    BlockData correctBlockStates(Player player, EquipmentSlot slot, ItemStack itemStack);

    default void acknowledgeBlockChanges(Player player, Location packetBlock, boolean placement) {
    }

    default boolean supportsJukeboxPlaying() {
        return false;
    }
    default void playJukeBoxSong(Location location, ItemStack itemStack) {
    }

    // Backpack cosmetic packet methods

    /**
     * Spawn an invisible armor stand for backpack display
     */
    default void spawnBackpackArmorStand(Player viewer, int entityId, Location location, ItemStack displayItem, boolean small) {
    }

    /**
     * Send entity head rotation packet
     */
    default void sendEntityHeadRotation(Player viewer, int entityId, float yaw) {
    }

    /**
     * Send entity destroy packet
     */
    default void sendEntityDestroy(Player viewer, int... entityIds) {
    }

    default void spawnTextDisplay(Player viewer, int entityId, UUID uuid, Location location) {
    }

    default void sendTextDisplayMetadata(Player viewer, int entityId, Component text, Vector3f scale,
                                         byte billboard, float viewRange, int lineWidth,
                                         int backgroundArgb, byte textOpacity, byte flags) {
    }

    /**
     * Send mount/ride packet (make entity ride another)
     */
    default void sendMountPacket(Player viewer, int vehicleId, int... passengerIds) {
    }

    /**
     * Keys that are used by vanilla Minecraft and should therefore be skipped
     * Some are accessed through API methods, others are just used internally
     */
    Set<String> vanillaKeys = Set.of("PublicBukkitValues", "display", "CustomModelData", "Damage", "AttributeModifiers",
        "Unbreakable", "CanDestroy", "slot", "count", "HideFlags", "CanPlaceOn", "Enchantments",
        "StoredEnchantments",
        "RepairCost", "CustomPotionEffects", "Potion", "CustomPotionColor", "Trim", "EntityTag",
        "pages", "filtered_pages", "filtered_title", "resolved", "generation", "author", "title",
        "BucketVariantTag", "Items", "LodestoneTracked", "LodestoneDimension", "LodestonePos",
        "ChargedProjectiles", "Charged", "DebugProperty", "Fireworks", "Explosion", "Flight",
        "map", "map_scale_direction", "map_to_lock", "Decorations", "SkullOwner", "Effects", "BlockEntityTag",
        "BlockStateTag");

    /**
     * Sets a component on an item using the DataComponents registry.
     * The parsed component is stored in ItemBuilder's generic components map
     * and applied later by {@link #applyGenericComponents(ItemStack, Map, Set)}.
     *
     * @param item         The ItemBuilder to modify
     * @param componentKey The component key (e.g. "food", "tool", "repairable")
     * @param component    The YAML value in the vanilla component format
     * @return true if the component was successfully parsed and stored
     */
    boolean setComponent(ItemBuilder item, String componentKey, Object component);

    /**
     * Applies all stored generic components to the final built ItemStack via NMS.
     * Called after ItemMeta is set during item building.
     *
     * @param itemStack  The ItemStack to apply components to
     * @param components Map of component keys to parsed NMS component objects
     * @return The modified ItemStack
     */
    default ItemStack applyGenericComponents(ItemStack itemStack, Map<String, Object> components) {
        return applyGenericComponents(itemStack, components, Set.of());
    }

    // Removals run last so they also override components inherited from the material.
    default ItemStack applyGenericComponents(ItemStack itemStack, Map<String, Object> components, Set<String> removals) {
        return itemStack;
    }

    /**
     * Inserts an item into the container at a block through the given side, like a hopper or crafter would.
     *
     * @return the part of the item that did not fit
     */
    default ItemStack insertItem(Block block, BlockFace side, ItemStack item) {
        // Without NMS, only storage containers whose slots all accept any item are filled.
        if (!(block.getState(false) instanceof Container container)) return item;
        Inventory inventory = container.getInventory();
        if (!Set.of(InventoryType.CHEST, InventoryType.BARREL, InventoryType.SHULKER_BOX, InventoryType.HOPPER,
                InventoryType.DROPPER, InventoryType.DISPENSER).contains(inventory.getType())) return item;
        int left = inventory.addItem(item.clone()).values().stream().mapToInt(ItemStack::getAmount).sum();
        return left == 0 ? ItemStack.empty() : item.asQuantity(left);
    }

    static String normalizeComponentKey(String key) {
        String normalized = key.toLowerCase(Locale.ROOT);
        return normalized.startsWith("minecraft:") ? normalized.substring("minecraft:".length()) : normalized;
    }

    class EmptyNMSHandler implements NMSHandler {

        @Override
        public boolean noteblockUpdatesDisabled() {
            return false;
        }

        @Override
        public boolean tripwireUpdatesDisabled() {
            return false;
        }

        @Override
        public boolean chorusPlantUpdatesDisabled() {
            return false;
        }

        @Override
        public ItemStack copyItemNBTTags(@NotNull ItemStack oldItem, @NotNull ItemStack newItem) {
            return newItem;
        }

        @Nullable
        @Override
        public BlockData correctBlockStates(Player player, EquipmentSlot slot, ItemStack itemStack) {
            return null;
        }

        @Override
        public boolean setComponent(ItemBuilder item, String componentKey, Object component) {
            return false;
        }

    }
}
