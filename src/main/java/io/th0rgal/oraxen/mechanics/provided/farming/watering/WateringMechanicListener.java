package io.th0rgal.oraxen.mechanics.provided.farming.watering;

import io.th0rgal.oraxen.api.OraxenBlocks;
import io.th0rgal.oraxen.api.OraxenItems;
import io.th0rgal.oraxen.items.ItemBuilder;
import io.th0rgal.oraxen.mechanics.MechanicFactory;
import io.th0rgal.oraxen.mechanics.provided.gameplay.noteblock.NoteBlockMechanic;
import io.th0rgal.oraxen.mechanics.provided.gameplay.noteblock.NoteBlockMechanicFactory;
import io.th0rgal.oraxen.mechanics.provided.gameplay.noteblock.farmblock.FarmBlockDryout;
import io.th0rgal.oraxen.protection.AntiGriefLib;
import io.th0rgal.oraxen.utils.BlockHelpers;
import io.th0rgal.oraxen.utils.wrappers.ParticleWrapper;
import org.bukkit.FluidCollisionMode;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.block.Block;
import org.bukkit.block.data.Levelled;
import org.bukkit.block.data.type.Farmland;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;

import static io.th0rgal.oraxen.mechanics.provided.gameplay.noteblock.NoteBlockMechanic.FARMBLOCK_KEY;

public class WateringMechanicListener implements Listener {

    private final MechanicFactory factory;

    public WateringMechanicListener(MechanicFactory factory) {
        this.factory = factory;
    }

    @EventHandler(ignoreCancelled = true)
    public void onRefillCan(PlayerInteractEvent event) {
        if (event.getHand() != EquipmentSlot.HAND) return;
        Player player = event.getPlayer();
        Block block = event.getClickedBlock();
        ItemStack item = player.getInventory().getItemInMainHand();
        String itemId = OraxenItems.getIdByItem(item);
        WateringMechanic mechanic = (WateringMechanic) factory.getMechanic(itemId);

        if (item.getType() == Material.AIR || mechanic == null || !mechanic.isEmpty()) return;
        if (event.getAction() != Action.RIGHT_CLICK_BLOCK || block == null) return;
        if (!AntiGriefLib.canInteract(player, block.getLocation())) return;

        ItemBuilder filledBuilder = OraxenItems.getItemById(mechanic.getFilledCanItem());
        if (filledBuilder == null) return;

        Block targetBlock = player.getTargetBlockExact(5, FluidCollisionMode.SOURCE_ONLY);
        if (targetBlock != null && targetBlock.getType() == Material.WATER) {
            if (!AntiGriefLib.canInteract(player, targetBlock.getLocation())) return;
            replaceSingleCan(player, item, filledBuilder.build());
            player.getWorld().playSound(player.getLocation(), Sound.ITEM_BUCKET_FILL, 1.0f, 1.0f);
            return;
        }

        if (block.getType() == Material.WATER_CAULDRON && block.getBlockData() instanceof Levelled cauldron) {
            int newLevel = cauldron.getLevel() - 1;
            if (newLevel <= 0) {
                block.setType(Material.CAULDRON);
            } else {
                cauldron.setLevel(newLevel);
                block.setBlockData(cauldron);
            }
            replaceSingleCan(player, item, filledBuilder.build());
            player.getWorld().playSound(player.getLocation(), Sound.ITEM_BUCKET_FILL, 1.0f, 1.0f);
        }
    }

    @EventHandler(priority = EventPriority.NORMAL, ignoreCancelled = true)
    public void onWateringFarmBlock(PlayerInteractEvent event) {
        if (event.getHand() != EquipmentSlot.HAND) return;
        Player player = event.getPlayer();
        Block block = event.getClickedBlock();
        ItemStack item = player.getInventory().getItemInMainHand();
        String itemId = OraxenItems.getIdByItem(item);
        WateringMechanic mechanic = (WateringMechanic) factory.getMechanic(itemId);

        if (item.getType() == Material.AIR || mechanic == null || !mechanic.isFilled()) return;
        if (event.getAction() != Action.RIGHT_CLICK_BLOCK || block == null) return;
        if (!AntiGriefLib.canInteract(player, block.getLocation())) return;

        ItemBuilder emptyBuilder = OraxenItems.getItemById(mechanic.getEmptyCanItem());
        if (emptyBuilder == null) return;

        NoteBlockMechanic noteMechanic = OraxenBlocks.getNoteBlockMechanic(block);
        if (noteMechanic != null && noteMechanic.hasDryout() && !noteMechanic.getDryout().isMoistFarmBlock()) {
            FarmBlockDryout farmMechanic = noteMechanic.getDryout();
            NoteBlockMechanicFactory.setBlockModel(block, farmMechanic.getMoistFarmBlock());
            BlockHelpers.getPDC(block).set(FARMBLOCK_KEY, PersistentDataType.INTEGER, farmMechanic.getDryoutTime());
        } else if (block.getType() == Material.FARMLAND) {
            Farmland data = ((Farmland) block.getBlockData());
            if (data.getMoisture() == data.getMaximumMoisture()) return;
            data.setMoisture(data.getMaximumMoisture());
            block.setBlockData(data);
        } else return;

        replaceSingleCan(player, item, emptyBuilder.build());
        player.getWorld().spawnParticle(ParticleWrapper.SPLASH, block.getLocation().add(0.5, 1, 0.5), 40);
        player.getWorld().playSound(block.getLocation(), Sound.ITEM_BUCKET_EMPTY, 1.0f, 1.0f);
    }

    private void replaceSingleCan(Player player, ItemStack handItem, ItemStack replacement) {
        if (handItem.getAmount() <= 1) {
            player.getInventory().setItemInMainHand(replacement);
            return;
        }
        handItem.setAmount(handItem.getAmount() - 1);
        for (ItemStack overflow : player.getInventory().addItem(replacement).values()) {
            player.getWorld().dropItemNaturally(player.getLocation(), overflow);
        }
    }
}
