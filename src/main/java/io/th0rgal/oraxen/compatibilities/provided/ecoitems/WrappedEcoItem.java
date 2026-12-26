package io.th0rgal.oraxen.compatibilities.provided.ecoitems;

import com.willfp.ecoitems.items.EcoItem;
import com.willfp.ecoitems.items.EcoItems;
import io.th0rgal.oraxen.commands.ReloadCommand;
import io.th0rgal.oraxen.utils.PluginUtils;
import io.th0rgal.oraxen.utils.SchedulerUtil;
import io.th0rgal.oraxen.utils.logs.Logs;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.inventory.ItemStack;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

public class WrappedEcoItem {

    // eco registers EcoItems items one to two ticks after EcoItems enables, which is always
    // after Oraxen loads its items, so the ids that failed are kept for a later reload.
    private static final Set<String> UNRESOLVED_IDS = ConcurrentHashMap.newKeySet();
    private static final long RELOAD_DELAY_TICKS = 3;

    private final String id;

    public WrappedEcoItem(ConfigurationSection section) {
        id = section.getString("id");
    }

    public WrappedEcoItem(String id) {
        this.id = id;
    }

    public ItemStack build() {
        if (id == null) return null;
        EcoItem ecoItem = PluginUtils.isEnabled("EcoItems") ? EcoItems.INSTANCE.getByID(id) : null;
        if (ecoItem == null) {
            UNRESOLVED_IDS.add(id);
            return null;
        }
        return ecoItem.getItemStack();
    }

    public static void scheduleReload() {
        SchedulerUtil.runTaskLater(RELOAD_DELAY_TICKS, WrappedEcoItem::reloadUnresolvedItems);
    }

    private static void reloadUnresolvedItems() {
        if (UNRESOLVED_IDS.isEmpty()) return;
        UNRESOLVED_IDS.clear();
        ReloadCommand.reloadItems(null);
        ReloadCommand.reloadRecipes(null);
        if (!UNRESOLVED_IDS.isEmpty())
            Logs.logWarning("The EcoItems items <blue>" + String.join(", ", UNRESOLVED_IDS) + "</blue> could not be found.");
    }
}
