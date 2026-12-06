package io.th0rgal.oraxen.recipes.listeners;

import io.th0rgal.oraxen.items.CraftRemainder;
import io.th0rgal.oraxen.recipes.RecipeCrafting;
import org.bukkit.Bukkit;
import org.bukkit.Effect;
import org.bukkit.Material;
import org.bukkit.Statistic;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.Container;
import org.bukkit.block.data.type.Crafter;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.CraftItemEvent;
import org.bukkit.event.inventory.InventoryAction;
import org.bukkit.event.inventory.InventoryMoveItemEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BiFunction;

final class CountedCrafting {
    private CountedCrafting() {}

    static void take(CraftItemEvent event, RecipeCrafting.Matcher matcher, RecipeCrafting.Match match, boolean allowShift,
                     BiFunction<RecipeCrafting.Match, ItemStack[], ItemStack> resultFactory) {
        // Vanilla takes one item per slot and can repeat internally on a shift-click.
        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player player)) return;
        boolean shift = event.getAction() == InventoryAction.MOVE_TO_OTHER_INVENTORY;
        if (shift && !allowShift) return;
        ItemStack[] matrix = event.getInventory().getMatrix();
        boolean crafted = false;
        while (match != null) {
            ItemStack result;
            try {
                result = resultFactory.apply(match, matrix);
            } catch (IllegalArgumentException | IllegalStateException exception) {
                break;
            }
            if (empty(result)) break;
            int craftedAmount = result.getAmount();
            if (!transfer(event, player, result)) break;
            consume(player, matrix, match.amounts());
            player.incrementStatistic(Statistic.CRAFT_ITEM, result.getType(), craftedAmount);
            crafted = true;
            if (!shift) break;
            match = matcher.match(matrix);
        }
        if (crafted) event.getInventory().setMatrix(matrix);
    }

    private static boolean transfer(CraftItemEvent event, Player player, ItemStack result) {
        PlayerInventory inventory = player.getInventory();
        return switch (event.getAction()) {
            case MOVE_TO_OTHER_INVENTORY -> {
                if (!fits(inventory, result)) yield false;
                inventory.addItem(result.clone());
                yield true;
            }
            case PICKUP_ALL, PICKUP_HALF, PICKUP_ONE, PICKUP_SOME -> {
                ItemStack cursor = event.getCursor();
                if (!empty(cursor)) {
                    if (!cursor.isSimilar(result) || cursor.getAmount() + result.getAmount() > cursor.getMaxStackSize())
                        yield false;
                    result.setAmount(cursor.getAmount() + result.getAmount());
                }
                player.setItemOnCursor(result);
                yield true;
            }
            case HOTBAR_SWAP -> {
                int slot = event.getHotbarButton();
                if (slot == -1 && empty(inventory.getItemInOffHand())) inventory.setItemInOffHand(result);
                else if (slot >= 0 && slot < 9 && empty(inventory.getItem(slot))) inventory.setItem(slot, result);
                else yield false;
                yield true;
            }
            case DROP_ALL_SLOT, DROP_ONE_SLOT -> {
                drop(player, result);
                yield true;
            }
            default -> false;
        };
    }

    private static boolean fits(PlayerInventory inventory, ItemStack result) {
        int remaining = result.getAmount();
        for (ItemStack item : inventory.getStorageContents()) {
            if (empty(item)) remaining -= result.getMaxStackSize();
            else if (item.isSimilar(result)) remaining -= Math.max(0, item.getMaxStackSize() - item.getAmount());
            if (remaining <= 0) return true;
        }
        return false;
    }

    private static void consume(Player player, ItemStack[] matrix, int[] amounts) {
        List<ItemStack> overflow = new ArrayList<>();
        for (int slot = 0; slot < amounts.length; slot++) {
            int amount = amounts[slot];
            if (amount == 0) continue;
            ItemStack item = matrix[slot];
            int left = item.getAmount() - amount;
            matrix[slot] = left == 0 ? null : item.asQuantity(left);
            ItemStack returned = CraftRemainder.of(item, amount);
            if (returned == null) continue;
            int remaining = returned.getAmount();
            if (matrix[slot] == null || matrix[slot].isSimilar(returned)) {
                int existing = matrix[slot] == null ? 0 : matrix[slot].getAmount();
                int inSlot = Math.min(remaining, Math.max(0, returned.getMaxStackSize() - existing));
                if (inSlot > 0) matrix[slot] = returned.asQuantity(existing + inSlot);
                remaining -= inSlot;
            }
            if (remaining > 0) overflow.addAll(stacks(returned, remaining));
        }
        if (!overflow.isEmpty())
            for (ItemStack item : player.getInventory().addItem(overflow.toArray(ItemStack[]::new)).values())
                for (ItemStack stack : stacks(item, item.getAmount())) drop(player, stack);
    }

    private static List<ItemStack> stacks(ItemStack item, int amount) {
        List<ItemStack> stacks = new ArrayList<>();
        for (int left = amount; left > 0; left -= item.getMaxStackSize())
            stacks.add(item.asQuantity(Math.min(left, item.getMaxStackSize())));
        return stacks;
    }

    private static void drop(Player player, ItemStack result) {
        var location = player.getEyeLocation();
        var item = player.getWorld().dropItem(location, result);
        item.setVelocity(location.getDirection().multiply(0.3));
        item.setPickupDelay(40);
        item.setThrower(player.getUniqueId());
    }

    static void consumeCrafterExtras(Block crafter, Inventory inventory, ItemStack[] matrix, RecipeCrafting.Match match) {
        // Let the crafter handle the last item and its remainder through the vanilla path.
        for (int slot = 0; slot < matrix.length; slot++) {
            int extra = match.amounts()[slot] - 1;
            if (extra <= 0) continue;
            ItemStack item = matrix[slot];
            inventory.setItem(slot, item.asQuantity(item.getAmount() - extra));
            Material remainder = item.getType().getCraftingRemainingItem();
            if (remainder != null) dispense(crafter, inventory, new ItemStack(remainder, extra));
        }
    }

    static void craftInCrafter(Block crafter, Inventory inventory, ItemStack[] matrix, int[] amounts, ItemStack result) {
        // Vanilla would still dispense the remainder of the base material, so this mirrors the crafter instead.
        if (crafter.getBlockData() instanceof Crafter data) {
            data.setCrafting(true);
            crafter.setBlockData(data, false);
        }
        if (crafter.getState(false) instanceof org.bukkit.block.Crafter state) state.setCraftingTicks(6);
        crafter.getWorld().playEffect(crafter.getLocation(), Effect.CRAFTER_CRAFT, 0);
        dispense(crafter, inventory, result);
        for (int slot = 0; slot < matrix.length; slot++) {
            int amount = amounts[slot];
            if (amount == 0) continue;
            ItemStack item = matrix[slot];
            inventory.setItem(slot, item.getAmount() == amount ? null : item.asQuantity(item.getAmount() - amount));
            ItemStack remainder = CraftRemainder.of(item, amount);
            if (remainder != null) for (ItemStack stack : stacks(remainder, remainder.getAmount()))
                dispense(crafter, inventory, stack);
        }
    }

    static int[] usedOnce(ItemStack[] matrix) {
        int[] amounts = new int[matrix.length];
        for (int slot = 0; slot < matrix.length; slot++) if (!empty(matrix[slot])) amounts[slot] = 1;
        return amounts;
    }

    private static void dispense(Block crafter, Inventory source, ItemStack item) {
        if (!(crafter.getBlockData() instanceof Crafter data)) return;
        String orientation = data.getOrientation().name();
        BlockFace front = BlockFace.valueOf(orientation.substring(0, orientation.indexOf('_')));
        Block output = crafter.getRelative(front);
        var location = crafter.getLocation().toCenterLocation().add(front.getDirection().multiply(0.7));
        if (Bukkit.isOwnedByCurrentRegion(output.getLocation()) && output.getState(false) instanceof org.bukkit.block.Crafter target) {
            Inventory destination = target.getInventory();
            InventoryMoveItemEvent move = new InventoryMoveItemEvent(source, item, destination, true);
            Bukkit.getPluginManager().callEvent(move);
            if (!move.isCancelled()) {
                item = insertIntoCrafter(target, destination, move.getItem());
                if (item == null) return;
            }
        } else if (Bukkit.isOwnedByCurrentRegion(output.getLocation()) && output.getState(false) instanceof Container container) {
            Inventory destination = container.getInventory();
            // Only use unrestricted storage slots. Sided inventories have their own insertion rules.
            InventoryType type = destination.getType();
            if (type == InventoryType.CHEST || type == InventoryType.BARREL || type == InventoryType.SHULKER_BOX
                    || type == InventoryType.HOPPER || type == InventoryType.DROPPER || type == InventoryType.DISPENSER) {
                InventoryMoveItemEvent move = new InventoryMoveItemEvent(source, item, destination, true);
                Bukkit.getPluginManager().callEvent(move);
                if (!move.isCancelled()) {
                    for (ItemStack overflow : destination.addItem(move.getItem()).values())
                        crafter.getWorld().dropItem(location, overflow);
                    return;
                }
            }
        }
        if (!Bukkit.isOwnedByCurrentRegion(location)) location = crafter.getLocation().toCenterLocation();
        crafter.getWorld().dropItem(location, item);
    }

    /** Inserts one item at a time like a vanilla crafter, which fills its enabled slots evenly. */
    @Nullable
    private static ItemStack insertIntoCrafter(org.bukkit.block.Crafter target, Inventory inventory, ItemStack item) {
        int left = item.getAmount();
        for (; left > 0; left--) {
            int slot = crafterSlot(target, inventory, item);
            if (slot < 0) break;
            ItemStack existing = inventory.getItem(slot);
            inventory.setItem(slot, item.asQuantity(empty(existing) ? 1 : existing.getAmount() + 1));
        }
        return left == 0 ? null : item.asQuantity(left);
    }

    private static int crafterSlot(org.bukkit.block.Crafter target, Inventory inventory, ItemStack item) {
        for (int slot = 0; slot < inventory.getSize(); slot++) {
            if (target.isSlotDisabled(slot)) continue;
            ItemStack existing = inventory.getItem(slot);
            if (empty(existing)) return slot;
            if (!existing.isSimilar(item) || existing.getAmount() >= existing.getMaxStackSize()) continue;
            if (!smallerCrafterStackAfter(target, inventory, slot, existing)) return slot;
        }
        return -1;
    }

    private static boolean smallerCrafterStackAfter(org.bukkit.block.Crafter target, Inventory inventory, int slot, ItemStack existing) {
        for (int other = slot + 1; other < inventory.getSize(); other++) {
            if (target.isSlotDisabled(other)) continue;
            ItemStack stack = inventory.getItem(other);
            if (empty(stack) || stack.getAmount() < existing.getAmount() && stack.isSimilar(existing)) return true;
        }
        return false;
    }

    private static boolean empty(ItemStack stack) {
        return stack == null || stack.isEmpty();
    }
}
