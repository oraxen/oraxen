package io.th0rgal.oraxen.utils.inventories;

import dev.triumphteam.gui.guis.Gui;
import dev.triumphteam.gui.guis.GuiItem;
import dev.triumphteam.gui.guis.PaginatedGui;
import io.th0rgal.oraxen.OraxenPlugin;
import io.th0rgal.oraxen.api.OraxenItems;
import io.th0rgal.oraxen.configs.Settings;
import io.th0rgal.oraxen.items.ItemBuilder;
import io.th0rgal.oraxen.items.ItemUpdater;
import io.th0rgal.oraxen.utils.AdventureUtils;
import io.th0rgal.oraxen.utils.ItemUtils;
import io.th0rgal.oraxen.utils.logs.Logs;
import org.apache.commons.io.FilenameUtils;
import org.bukkit.Material;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;

import java.io.File;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

public class ItemsView {

    // Every player builds their own view, so each conflict is only reported once per reload.
    private static final Set<String> WARNED_SLOT_CONFLICTS = ConcurrentHashMap.newKeySet();

    private final YamlConfiguration settings = OraxenPlugin.get().getConfigsManager().getSettings();
    private final int rows = Math.clamp(settings.getInt("inventory.rows", 6), 2, 6);
    private final int capacity = (rows - 1) * 9;
    private final int pageSize = Math.clamp(settings.getInt("inventory.slots", capacity), 1, capacity);

    PaginatedGui mainGui;

    public PaginatedGui create() {
        final Map<File, PaginatedGui> files = new HashMap<>();
        for (final File file : OraxenItems.getMap().keySet()) {
            final List<ItemBuilder> unexcludedItems = OraxenItems.getUnexcludedItems(file);
            if (!unexcludedItems.isEmpty())
                files.put(file, createSubGUI(file.getName(), unexcludedItems));
        }

        //Get max between the highest slot and the number of files
        int highestUsedSlot = files.keySet().stream()
                .map(this::getGuiItemSlot)
                .map(GuiItemSlot::slot)
                .max(Comparator.naturalOrder())
                .map(slot -> Math.max(slot, files.keySet().size() - 1))
                .orElse(files.keySet().size() - 1);
        GuiItem emptyGuiItem = new GuiItem(Material.AIR);
        List<GuiItem> guiItems = new ArrayList<>(Collections.nCopies(highestUsedSlot + 1, emptyGuiItem));

        Map<Integer, File> slotOwners = new HashMap<>();
        for (Map.Entry<File, PaginatedGui> entry : files.entrySet()) {
            int slot = getGuiItemSlot(entry.getKey()).slot();
            if (slot == -1) continue;
            File previous = slotOwners.put(slot, entry.getKey());
            if (previous != null && WARNED_SLOT_CONFLICTS.add(previous.getPath() + "|" + entry.getKey().getPath()))
                Logs.logWarning("Item files <blue>" + previous.getName() + "</blue> and <blue>" + entry.getKey().getName() + "</blue> use the same inventory slot <blue>" + (slot + 1) + "</blue>, only <blue>" + entry.getKey().getName() + "</blue> is shown.");
            guiItems.set(slot, new GuiItem(getGuiItemSlot(entry.getKey()).itemStack, e -> entry.getValue().open(e.getWhoClicked())));
        }

        // Add all items without a specified slot to the earliest available slot
        for (Map.Entry<File, PaginatedGui> entry : files.entrySet()) {
            GuiItemSlot guiItemSlot = getGuiItemSlot(entry.getKey());
            if (guiItemSlot.slot != -1) continue;
            guiItems.set(guiItems.indexOf(emptyGuiItem), new GuiItem(guiItemSlot.itemStack(), e -> entry.getValue().open(e.getWhoClicked())));
        }

        mainGui = Gui.paginated().rows(rows).pageSize(pageSize).title(Settings.ORAXEN_INV_TITLE.toComponent()).create();
        mainGui.addItem(guiItems.toArray(new GuiItem[]{}));

        ItemStack previousPage = InventoryIcons.resolve(Settings.ORAXEN_INV_PREVIOUS_ICON, "arrow_previous_icon", Material.ARROW)
                .setDisplayName("Previous Page").build();
        mainGui.setItem(rows, 2, new GuiItem(previousPage, event -> {
            mainGui.previous();
            event.setCancelled(true);
        }));

        ItemStack nextPage = InventoryIcons.resolve(Settings.ORAXEN_INV_NEXT_ICON, "arrow_next_icon", Material.ARROW)
                .setDisplayName("Next Page").build();
        mainGui.setItem(rows, 8, new GuiItem(nextPage, event -> {
            mainGui.next();
            event.setCancelled(true);
        }));

        ItemStack exitIcon = InventoryIcons.resolve(Settings.ORAXEN_INV_EXIT, "exit_icon", Material.BARRIER)
                .setDisplayName("Exit").build();
        mainGui.setItem(rows, 5, new GuiItem(exitIcon, event -> event.getWhoClicked().closeInventory()));

        return mainGui;
    }

    static void resetWarnings() {
        WARNED_SLOT_CONFLICTS.clear();
    }

    private PaginatedGui createSubGUI(final String fileName, final List<ItemBuilder> items) {
        final PaginatedGui gui = Gui.paginated().rows(rows).pageSize(pageSize).title(AdventureUtils.MINI_MESSAGE.deserialize(settings.getString(
                        String.format("inventory.layout.%s.title", FilenameUtils.getBaseName(fileName)), Settings.ORAXEN_INV_TITLE.toString())
                .replace("<main_menu_title>", Settings.ORAXEN_INV_TITLE.toString()))).create();
        gui.disableAllInteractions();

        for (ItemBuilder builder : items) {
            if (builder == null) continue;
            ItemStack itemStack = builder.build();
            if (ItemUtils.isEmpty(itemStack)) continue;

            gui.addItem(new GuiItem(itemStack, e -> e.getWhoClicked().getInventory().addItem(ItemUpdater.updateItem(e.getCurrentItem().clone()))));
        }

        ItemStack nextPage = InventoryIcons.resolve(Settings.ORAXEN_INV_NEXT_ICON, "arrow_next_icon", Material.ARROW)
                .setDisplayName("Next Page").build();
        ItemStack previousPage = InventoryIcons.resolve(Settings.ORAXEN_INV_PREVIOUS_ICON, "arrow_previous_icon", Material.ARROW)
                .setDisplayName("Previous Page").build();
        ItemStack exitIcon = InventoryIcons.resolve(Settings.ORAXEN_INV_EXIT, "exit_icon", Material.BARRIER)
                .setDisplayName("Exit").build();

        if (gui.getPagesNum() > 1) {
            gui.setItem(rows, 2, new GuiItem(previousPage, event -> gui.previous()));
            gui.setItem(rows, 8, new GuiItem(nextPage, event -> gui.next()));
        }

        gui.setItem(rows, 5, new GuiItem(exitIcon, event -> mainGui.open(event.getWhoClicked())));

        return gui;
    }

    private record GuiItemSlot(ItemStack itemStack, Integer slot) {

    }

    private GuiItemSlot getGuiItemSlot(final File file) {
        ItemStack itemStack;
        String fileName = FilenameUtils.getBaseName(file.getName());
        //Material of category itemstack. if no material is set, set it to the first item of the category
        Optional<String> icon = Optional.ofNullable(settings.getString(String.format("inventory.layout.%s.icon", fileName)));
        String displayName = settings.getString(String.format("inventory.layout.%s.name", fileName), "<green>" + file.getName());

        itemStack = icon.map(OraxenItems::getItemById).map(ItemBuilder::clone)
                .orElse(OraxenItems.getMap().get(file).values().stream().findFirst().orElse(new ItemBuilder(Material.PAPER)))
                .clone().addItemFlags(ItemFlag.HIDE_ATTRIBUTES).setItemName(displayName).setDisplayName(displayName).setLore(new ArrayList<>()).build();

        // avoid possible bug if isOraxenItems is available but can't be an itemstack
        if (itemStack == null) itemStack = new ItemBuilder(Material.PAPER).setDisplayName(displayName).build();
        int slot = settings.getInt(String.format("inventory.layout.%s.slot", FilenameUtils.getBaseName(file.getName())), 0) - 1;
        return new GuiItemSlot(itemStack, slot);
    }
}
