package io.th0rgal.oraxen.mechanics.provided.gameplay.furniture;

import com.jeff_media.morepersistentdatatypes.DataType;
import io.th0rgal.oraxen.OraxenPlugin;
import io.th0rgal.oraxen.api.OraxenFurniture;
import io.th0rgal.oraxen.configs.Settings;
import io.th0rgal.oraxen.mechanics.provided.gameplay.furniture.text.FurnitureTextRegistry;
import io.th0rgal.oraxen.utils.BlockHelpers;
import io.th0rgal.oraxen.utils.SchedulerUtil;
import org.bukkit.Bukkit;
import org.bukkit.Chunk;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.world.ChunkLoadEvent;
import org.bukkit.event.world.EntitiesLoadEvent;
import org.bukkit.event.world.EntitiesUnloadEvent;
import org.bukkit.persistence.PersistentDataType;

import static io.th0rgal.oraxen.mechanics.provided.gameplay.furniture.FurnitureMechanic.ORIENTATION_KEY;
import static io.th0rgal.oraxen.mechanics.provided.gameplay.furniture.FurnitureMechanic.ROOT_KEY;

public class FurnitureUpdater implements Listener {

    public FurnitureUpdater() {
        Bukkit.getPluginManager().registerEvent(EntitiesLoadEvent.class, this, EventPriority.NORMAL, (listener, event) ->
                {
                    if (!FurnitureFactory.isEnabled()) return;
                    ((EntitiesLoadEvent) event).getEntities().stream().filter(OraxenFurniture::isBaseEntity).forEach(entity ->
                            SchedulerUtil.runForEntity(entity, () -> {
                                if (!entity.isValid()) return;
                                if (Settings.UPDATE_FURNITURE.toBool() && Settings.UPDATE_FURNITURE_ON_LOAD.toBool()) {
                                    OraxenFurniture.updateFurniture(entity);
                                }
                                if (entity.isValid()) FurnitureFactory.registerTextEntity(entity);
                            }));
                }
                , OraxenPlugin.get());

        Bukkit.getPluginManager().registerEvent(EntitiesUnloadEvent.class, this, EventPriority.NORMAL, (listener, event) ->
                {
                    if (!FurnitureFactory.isEnabled()) return;
                    ((EntitiesUnloadEvent) event).getEntities().stream()
                            .filter(OraxenFurniture::isBaseEntity)
                            .forEach(entity -> FurnitureTextRegistry.unregister(entity.getUniqueId(), entity.getEntityId()));
                }
                , OraxenPlugin.get());

        if (Settings.UPDATE_FURNITURE.toBool() && Settings.EXPERIMENTAL_FIX_BROKEN_FURNITURE.toBool()) {
            Bukkit.getPluginManager().registerEvent(ChunkLoadEvent.class, this, EventPriority.NORMAL, ((listener, event) -> {
                if (!FurnitureFactory.isEnabled()) return;
                Chunk chunk = ((ChunkLoadEvent) event).getChunk();
                for (Block block : BlockHelpers.getBlocksWithCustomData(OraxenPlugin.get(), chunk)) {
                    Location blockLocation = block.getLocation();
                    SchedulerUtil.runAtLocationLater(blockLocation, 1L, () -> {
                        if (!blockLocation.isChunkLoaded()) return;
                        Block loadedBlock = blockLocation.getBlock();
                        FurnitureMechanic mechanic = OraxenFurniture.getFurnitureMechanic(loadedBlock);
                        if (mechanic == null) {
                            if (OraxenFurniture.hasFurnitureBlockMarker(loadedBlock))
                                OraxenFurniture.remove(blockLocation, null);
                            return;
                        }
                        if (mechanic.getBaseEntity(loadedBlock) != null) return;

                        String serializedRoot = BlockHelpers.getPDC(loadedBlock).get(ROOT_KEY, DataType.STRING);
                        BlockLocation parsedRoot = BlockLocation.parseOrNull(serializedRoot);
                        if (parsedRoot == null) return;
                        Location rootLoc = parsedRoot.toLocation(loadedBlock.getWorld());
                        float yaw = BlockHelpers.getPDC(loadedBlock).getOrDefault(ORIENTATION_KEY, PersistentDataType.FLOAT, 0f);
                        Runnable repair = () -> {
                            if (!rootLoc.isChunkLoaded()) return;
                            if (mechanic.getBaseEntity(rootLoc.getBlock()) != null) return;
                            mechanic.getLocations(yaw, rootLoc, mechanic.getBarriers()).forEach(loc -> {
                                if (Bukkit.isOwnedByCurrentRegion(loc)) {
                                    loc.getBlock().setType(Material.AIR);
                                    BlockHelpers.removePDC(loc.getBlock());
                                }
                            });
                            mechanic.place(rootLoc, yaw, BlockFace.UP);
                        };
                        if (Bukkit.isOwnedByCurrentRegion(rootLoc)) {
                            repair.run();
                        } else {
                            SchedulerUtil.runAtLocation(rootLoc, repair);
                        }
                    });
                }
            }), OraxenPlugin.get());
        }
    }

}
