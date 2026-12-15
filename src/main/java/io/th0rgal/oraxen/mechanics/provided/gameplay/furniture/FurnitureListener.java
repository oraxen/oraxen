package io.th0rgal.oraxen.mechanics.provided.gameplay.furniture;

import io.papermc.paper.event.player.PrePlayerAttackEntityEvent;
import io.th0rgal.oraxen.api.OraxenBlocks;
import io.th0rgal.oraxen.api.OraxenFurniture;
import io.th0rgal.oraxen.api.OraxenItems;
import io.th0rgal.oraxen.api.events.furniture.OraxenFurnitureBreakEvent;
import io.th0rgal.oraxen.api.events.furniture.OraxenFurnitureInteractEvent;
import io.th0rgal.oraxen.compatibilities.provided.blocklocker.BlockLockerCompatibility;
import io.th0rgal.oraxen.api.events.furniture.OraxenFurniturePlaceEvent;
import io.th0rgal.oraxen.configs.Message;
import io.th0rgal.oraxen.mechanics.provided.gameplay.limitedplacing.LimitedPlacing;
import io.th0rgal.oraxen.mechanics.provided.gameplay.noteblock.NoteBlockMechanic;
import io.th0rgal.oraxen.mechanics.provided.gameplay.storage.StorageMechanic;
import io.th0rgal.oraxen.utils.*;
import io.th0rgal.oraxen.utils.breaker.BreakerSystem;
import io.th0rgal.oraxen.utils.breaker.HardnessModifier;
import io.th0rgal.oraxen.utils.breaker.SyntheticBlockInteract;
import io.th0rgal.oraxen.protection.AntiGriefLib;
import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.*;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockExplodeEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.entity.ProjectileHitEvent;
import org.bukkit.event.hanging.HangingBreakEvent;
import org.bukkit.event.hanging.HangingBreakByEntityEvent;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryCreativeEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.event.player.PlayerArmorStandManipulateEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.util.RayTraceResult;

import java.util.List;
import java.util.Objects;

import static io.th0rgal.oraxen.mechanics.provided.gameplay.furniture.FurnitureMechanic.FURNITURE_KEY;
import static io.th0rgal.oraxen.mechanics.provided.gameplay.furniture.FurnitureMechanic.rotationToYaw;

public class FurnitureListener implements Listener {

    public FurnitureListener() {
        // BreakerSystem no longer requires a packet library, register unconditionally.
        BreakerSystem.registerModifier(FurnitureListener.class, getHardnessModifier());
    }

    private HardnessModifier getHardnessModifier() {
        return new HardnessModifier() {

            @Override
            public boolean isTriggered(final Player player, final Block block, final ItemStack tool) {
                FurnitureMechanic mechanic = OraxenFurniture.getFurnitureMechanic(block);

                return mechanic != null && mechanic.isBreakable() && mechanic.hasHardness();
            }

            @Override
            public void breakBlock(final Player player, final Block block, final ItemStack tool) {
                block.setType(Material.AIR);
            }

            @Override
            public long getPeriod(final Player player, final Block block, final ItemStack tool) {
                FurnitureMechanic mechanic = OraxenFurniture.getFurnitureMechanic(block);
                if (mechanic == null)
                    return 0;

                final long hardness = mechanic.getHardness();
                double modifier = 1;
                if (mechanic.getDrop().canDrop(tool)) {
                    modifier *= 0.4;
                    if (mechanic.getDrop().isTypeEnough(tool)) {
                        final int diff = mechanic.getDrop().getDiff(tool);
                        if (diff >= 1)
                            modifier *= Math.pow(0.9, diff);
                    }
                }
                long period = (long) (hardness * modifier);
                return period == 0 && mechanic.hasHardness() ? 1 : period;
            }
        };
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onItemFrameRotate(PlayerInteractEntityEvent event) {
        if (!FurnitureFactory.isEnabled()) return;
        if (!(event.getRightClicked() instanceof ItemFrame frame))
            return;
        FurnitureMechanic mechanic = OraxenFurniture.getFurnitureMechanic(frame);
        if (mechanic == null || mechanic.isRotatable())
            return;
        event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onArmorStandManipulate(PlayerArmorStandManipulateEvent event) {
        if (!FurnitureFactory.isEnabled()) return;
        if (!(event.getRightClicked() instanceof ArmorStand armorStand)) return;
        FurnitureMechanic mechanic = OraxenFurniture.getFurnitureMechanic(armorStand);
        if (mechanic == null || mechanic.getFurnitureType() != FurnitureMechanic.FurnitureType.ARMOR_STAND) return;
        event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onLimitedPlacing(final PlayerInteractEvent event) {
        if (!FurnitureFactory.isEnabled()) return;
        Block block = event.getClickedBlock();
        BlockFace blockFace = event.getBlockFace();
        ItemStack item = event.getItem();

        if (item == null || block == null || event.getHand() != EquipmentSlot.HAND)
            return;
        if (event.getAction() != Action.RIGHT_CLICK_BLOCK)
            return;
        FurnitureMechanic mechanic = OraxenFurniture.getFurnitureMechanic(OraxenItems.getIdByItem(item));
        if (mechanic == null || !mechanic.hasLimitedPlacing())
            return;

        if (!event.getPlayer().isSneaking() && BlockHelpers.isInteractable(block))
            return;

        LimitedPlacing limitedPlacing = mechanic.getLimitedPlacing();
        Block belowPlaced = block.getRelative(blockFace).getRelative(BlockFace.DOWN);

        if (limitedPlacing.isNotPlacableOn(block, blockFace))
            event.setCancelled(true);
        else if (limitedPlacing.isRadiusLimited()) {
            LimitedPlacing.RadiusLimitation radiusLimitation = limitedPlacing.getRadiusLimitation();
            int radius = radiusLimitation.getRadius();
            int amount = radiusLimitation.getAmount();
            // Folia thread-checks the whole box searched by getNearbyEntities; a
            // config-sized radius can reach chunks outside the owning region, so
            // clamp the scan to stay within the region's guaranteed buffer.
            int scanRadius = Math.min(radius, 32);
            if (block.getWorld().getNearbyEntities(block.getLocation(), scanRadius, scanRadius, scanRadius).stream()
                    .filter(OraxenFurniture::isBaseEntity)
                    .filter(e -> OraxenFurniture.getFurnitureMechanic(e).getItemID().equals(mechanic.getItemID()))
                    .filter(e -> e.getLocation().distanceSquared(block.getLocation()) <= radius * radius)
                    .count() >= amount)
                event.setCancelled(true);
        } else if (limitedPlacing.getType() == LimitedPlacing.LimitedPlacingType.ALLOW) {
            if (!limitedPlacing.checkLimitedMechanic(belowPlaced))
                event.setCancelled(true);
        } else if (limitedPlacing.getType() == LimitedPlacing.LimitedPlacingType.DENY) {
            if (limitedPlacing.checkLimitedMechanic(belowPlaced))
                event.setCancelled(true);
        }
    }

    @EventHandler(ignoreCancelled = true, priority = EventPriority.NORMAL)
    public void onFurniturePlace(final PlayerInteractEvent event) {
        if (!FurnitureFactory.isEnabled()) return;
        final Player player = event.getPlayer();
        final Block placedAgainst = event.getClickedBlock();
        final EquipmentSlot hand = event.getHand();
        Block block = getTarget(placedAgainst, event.getBlockFace());
        ItemStack item = event.getItem();
        FurnitureMechanic mechanic = getMechanic(item, player, block);

        if (mechanic == null || item == null || hand != EquipmentSlot.HAND)
            return;
        if (block == null || !placedAgainst.canPlace(block.getBlockData()))
            return;
        if (event.useInteractedBlock() == Event.Result.DENY)
            return;
        if (event.useItemInHand() == Event.Result.DENY)
            return;
        if (event.getAction() != Action.RIGHT_CLICK_BLOCK)
            return;
        if (!player.isSneaking() && BlockHelpers.isInteractable(placedAgainst))
            return;

        final BlockData currentBlockData = block.getBlockData();

        Block farm = block.getRelative(BlockFace.DOWN);
        if (mechanic.farmlandRequired && farm.getType() != Material.FARMLAND)
            return;

        if (mechanic.farmblockRequired) {
            if (farm.getType() != Material.NOTE_BLOCK)
                return;
            NoteBlockMechanic farmMechanic = OraxenBlocks.getNoteBlockMechanic(farm);
            if (farmMechanic == null || !farmMechanic.hasDryout())
                return;
            if (!farmMechanic.getDryout().isFarmBlock())
                return;
        }

        BlockPlaceEvent blockPlaceEvent = new BlockPlaceEvent(block, block.getState(), placedAgainst, item, player,
                true, hand);

        final Rotation rotation = getRotation(player.getEyeLocation().getYaw(), mechanic);
        final float yaw = rotationToYaw(rotation);
        if (player.getGameMode() == GameMode.ADVENTURE)
            blockPlaceEvent.setCancelled(true);
        if (mechanic.notEnoughSpace(yaw, block.getLocation())) {
            blockPlaceEvent.setCancelled(true);
            Message.NOT_ENOUGH_SPACE.send(player);
        }

        blockPlaceEvent.callEvent();
        if (!blockPlaceEvent.canBuild() || blockPlaceEvent.isCancelled()) {
            block.setBlockData(currentBlockData);
            return;
        }

        Entity baseEntity = mechanic.place(block.getLocation(), item, yaw, event.getBlockFace(), true);
        if (baseEntity == null) {
            block.setBlockData(currentBlockData);
            return;
        }
        Utils.swingHand(player, event.getHand());

        final OraxenFurniturePlaceEvent furniturePlaceEvent = new OraxenFurniturePlaceEvent(mechanic, block, baseEntity,
                player, item, hand);
        if (!furniturePlaceEvent.callEvent()) {
            OraxenFurniture.remove(baseEntity, null);
            block.setBlockData(currentBlockData);
            return;
        }

        if (!player.getGameMode().equals(GameMode.CREATIVE))
            item.setAmount(item.getAmount() - 1);
        event.setUseInteractedBlock(Event.Result.DENY);
        baseEntity.getWorld().sendGameEvent(player, GameEvent.BLOCK_PLACE, baseEntity.getLocation().toVector());
        mechanic.runPlaceEvents(player, baseEntity);
    }

    private Block getTarget(Block placedAgainst, BlockFace blockFace) {
        Block target;
        if (placedAgainst == null)
            return null;
        if (BlockHelpers.isReplaceable(placedAgainst))
            target = placedAgainst;
        else {
            target = placedAgainst.getRelative(blockFace);
            if (!BlockHelpers.isReplaceable(target) && !target.getType().isAir() && !target.isLiquid()
                    && target.getType() != Material.LIGHT)
                return null;
        }
        return target;
    }

    private FurnitureMechanic getMechanic(ItemStack item, Player player, Block placed) {
        final String itemID = OraxenItems.getIdByItem(item);
        if (placed == null || itemID == null)
            return null;
        if (FurnitureFactory.getInstance().isNotImplementedIn(itemID) || BlockHelpers.isStandingInside(player, placed))
            return null;
        if (!AntiGriefLib.canBuild(player, placed.getLocation()))
            return null;
        if (OraxenFurniture.isFurniture(placed))
            return null;

        return FurnitureFactory.getInstance().getMechanic(item);
    }

    private Rotation getRotation(final double yaw, FurnitureMechanic mechanic) {
        FurnitureMechanic.RestrictedRotation restrictedRotation = mechanic.getRestrictedRotation();
        int id = (int) (((Location.normalizeYaw((float) yaw) + 180) * 8 / 360) + 0.5) % 8;
        int offset = restrictedRotation == FurnitureMechanic.RestrictedRotation.STRICT ? 0 : 1;
        if (restrictedRotation != FurnitureMechanic.RestrictedRotation.NONE && id % 2 != 0)
            id -= offset;
        return Rotation.values()[id];
    }

    /**
     * Prevents ItemFrame based furniture from breaking due to being in a barrier
     * block
     */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onHangingBreak(final HangingBreakEvent event) {
        if (!FurnitureFactory.isEnabled()) return;
        Entity entity = event.getEntity();
        if (event instanceof HangingBreakByEntityEvent entityBreak && entityBreak.getRemover() instanceof Player)
            return;

        FurnitureMechanic mechanic = OraxenFurniture.getFurnitureMechanic(entity);
        if (mechanic == null) {
            if (!OraxenFurniture.isOrphanFurnitureEntity(entity))
                return;
            event.setCancelled(true);
            OraxenFurniture.remove(entity, null);
            return;
        }
        entity = mechanic.getBaseEntity(entity);
        if (entity == null)
            return;

        event.setCancelled(true);
        if (!mechanic.isBreakable()) return;
        if (event.getCause() != HangingBreakEvent.RemoveCause.EXPLOSION
                && event.getCause() != HangingBreakEvent.RemoveCause.ENTITY
                && (mechanic.hasBarriers(entity) || mechanic.hasHitbox()))
            return;
        OraxenFurniture.remove(entity, null);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onPlayerBreakHanging(final EntityDamageByEntityEvent event) {
        if (!FurnitureFactory.isEnabled()) return;
        Entity entity = event.getEntity();
        if (!(event.getDamager() instanceof Player player))
            return;
        FurnitureMechanic mechanic = OraxenFurniture.getFurnitureMechanic(entity);
        if (mechanic == null) {
            if (!OraxenFurniture.isOrphanFurnitureEntity(entity))
                return;

            event.setCancelled(true);
            if (!AntiGriefLib.canBreak(player, entity.getLocation()))
                return;

            if (OraxenFurniture.remove(entity, player))
                event.setCancelled(false);
            return;
        }

        event.setCancelled(true);
        entity = mechanic.getBaseEntity(entity);
        if (entity == null)
            return;
        if (!mechanic.isBreakable()) return;
        if (!AntiGriefLib.canBreak(player, entity.getLocation()))
            return;
        OraxenFurnitureBreakEvent furnitureBreakEvent = new OraxenFurnitureBreakEvent(mechanic, entity, player,
                entity.getLocation().getBlock());
        if (!furnitureBreakEvent.callEvent())
            return;
        if (OraxenFurniture.remove(entity, player, furnitureBreakEvent.getDrop()))
            event.setCancelled(false);
    }

    // TODO This should take hardness into account.
    // Probably best to find the closest barrier to furniture. If none instabreak
    // Otherwise check hardness and handle breaking like normal
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onBreakingCustomFurniture(final BlockBreakEvent event) {
        if (!FurnitureFactory.isEnabled()) return;
        final Block block = event.getBlock();
        Player player = event.getPlayer();

        FurnitureMechanic mechanic = OraxenFurniture.getFurnitureMechanic(block);
        if (mechanic == null) {
            if (!BlockHelpers.getPDC(block).has(FURNITURE_KEY, PersistentDataType.STRING))
                return;

            event.setCancelled(true);
            if (OraxenFurniture.remove(block.getLocation(), player))
                event.setCancelled(false);
            event.setDropItems(false);
            return;
        }
        Entity baseEntity = mechanic.getBaseEntity(block);
        if (baseEntity == null)
            return;

        event.setCancelled(true);
        if (!mechanic.isBreakable()) return;
        OraxenFurnitureBreakEvent furnitureBreakEvent = new OraxenFurnitureBreakEvent(mechanic, baseEntity, player,
                block);
        if (!furnitureBreakEvent.callEvent())
            return;
        // If successfully removed, un-cancel the event
        if (OraxenFurniture.remove(block.getLocation(), player, furnitureBreakEvent.getDrop()))
            event.setCancelled(false);
        event.setDropItems(false);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onBlockExplosion(BlockExplodeEvent event) {
        if (!FurnitureFactory.isEnabled()) return;
        protectUnbreakableFurniture(event.blockList());
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onEntityExplosion(EntityExplodeEvent event) {
        if (!FurnitureFactory.isEnabled()) return;
        protectUnbreakableFurniture(event.blockList());
    }

    private void protectUnbreakableFurniture(List<Block> blocks) {
        blocks.removeIf(block -> {
            FurnitureMechanic mechanic = OraxenFurniture.getFurnitureMechanic(block);
            return mechanic != null && !mechanic.isBreakable();
        });
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onProjectileHitFurniture(final ProjectileHitEvent event) {
        if (!FurnitureFactory.isEnabled()) return;
        Block block = event.getHitBlock();
        Entity hitEntity = event.getHitEntity();
        Projectile projectile = event.getEntity();
        Player player = projectile.getShooter() instanceof Player ? (Player) projectile.getShooter() : null;
        if (player != null && !Bukkit.isOwnedByCurrentRegion(player)) {
            // A shooter owned by another region cannot be checked or credited from this thread (Folia).
            if (isProjectileHitFurniture(block, hitEntity)) event.setCancelled(true);
            return;
        }
        Location location = block != null && block.getType() == Material.BARRIER ? block.getLocation()
                : hitEntity != null ? hitEntity.getLocation() : null;
        if (location == null || !isProjectileHitFurniture(block, hitEntity)) return;

        FurnitureMechanic mechanic = block != null ? OraxenFurniture.getFurnitureMechanic(block)
                : OraxenFurniture.getFurnitureMechanic(hitEntity);
        if (mechanic != null && !mechanic.isBreakable()) {
            event.setCancelled(true);
            return;
        }
        if (player != null && !AntiGriefLib.canBreak(player, location)) {
            event.setCancelled(true);
            return;
        }

        // Do not break furniture with a hitbox unless it is a block-breaking explosive
        if (projectile instanceof Explosive && !projectile.getType().name().contains("WIND_CHARGE")) {
            event.setCancelled(true);
            OraxenFurniture.remove(location, player);
        }
    }

    private boolean isProjectileHitFurniture(Block block, Entity hitEntity) {
        if (block != null)
            return OraxenFurniture.isFurniture(block) || OraxenFurniture.hasFurnitureBlockMarker(block);
        return hitEntity != null && (OraxenFurniture.isFurniture(hitEntity)
                || OraxenFurniture.isOrphanFurnitureEntity(hitEntity));
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onProjectileDamageFurniture(final EntityDamageByEntityEvent event) {
        if (!FurnitureFactory.isEnabled()) return;
        Entity furniture = event.getEntity();
        FurnitureMechanic mechanic = OraxenFurniture.getFurnitureMechanic(furniture);
        if (!(event.getDamager() instanceof Projectile projectile))
            return;
        if (mechanic == null && !OraxenFurniture.isOrphanFurnitureEntity(furniture))
            return;
        Player player = projectile.getShooter() instanceof Player ? (Player) projectile.getShooter() : null;

        event.setCancelled(true);
        // A shooter owned by another region cannot be checked or credited from this thread (Folia).
        if (player != null && !Bukkit.isOwnedByCurrentRegion(player)) return;
        if (mechanic != null && !mechanic.isBreakable()) return;
        if ((mechanic != null && mechanic.hasBarriers()) || !isDamagingProjectile(projectile))
            return;
        if (player != null && !AntiGriefLib.canBreak(player, furniture.getLocation()))
            return;

        OraxenFurniture.remove(furniture, player);
    }

    private static boolean isDamagingProjectile(Projectile projectile) {
        return projectile instanceof AbstractArrow || projectile instanceof Fireball;
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPlayerInteractFurniture(PlayerInteractEntityEvent event) {
        if (!FurnitureFactory.isEnabled()) return;
        Entity baseEntity = event.getRightClicked();
        final Player player = event.getPlayer();
        EquipmentSlot hand = event.getHand();
        boolean solidHitbox = FurnitureMechanic.isSolidHitbox(baseEntity);
        if (solidHitbox) event.setCancelled(true);

        if (!AntiGriefLib.canInteract(player, baseEntity.getLocation()))
            return;
        FurnitureMechanic mechanic = OraxenFurniture.getFurnitureMechanic(baseEntity);
        if (mechanic == null)
            return;
        Entity resolvedBaseEntity = baseEntity instanceof Interaction || solidHitbox
                ? mechanic.getBaseEntity(baseEntity) : baseEntity;
        if (solidHitbox && (resolvedBaseEntity == null || !Bukkit.isOwnedByCurrentRegion(resolvedBaseEntity))) return;
        if (!BlockLockerCompatibility.canInteract(player, blockLockerBlock(mechanic, resolvedBaseEntity, baseEntity.getLocation().getBlock()), mechanic)) {
            event.setCancelled(true);
            return;
        }
        if (resolvedBaseEntity != null) baseEntity = resolvedBaseEntity;
        ItemStack itemInHand = hand == EquipmentSlot.HAND ? player.getInventory().getItemInMainHand()
                : player.getInventory().getItemInOffHand();
        new OraxenFurnitureInteractEvent(mechanic, baseEntity, player, itemInHand, hand).callEvent();
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPlayerClickOnFurniture(final PlayerInteractEvent event) {
        if (!FurnitureFactory.isEnabled() || SyntheticBlockInteract.isActive()) return;
        final Action action = event.getAction();
        final EquipmentSlot hand = event.getHand();
        if (!isMainHandBlockClick(action, hand) || event.useInteractedBlock() == Event.Result.DENY)
            return;
        final Block block = event.getClickedBlock();
        if (block == null || block.getType() != Material.BARRIER)
            return;
        final Player player = event.getPlayer();
        if (!canInteractWithBarrier(event, player, block))
            return;

        final FurnitureMechanic mechanic = OraxenFurniture.getFurnitureMechanic(block);
        if (mechanic == null)
            return;
        final Entity baseEntity = mechanic.getBaseEntity(block);
        if (baseEntity == null)
            return;

        if (action == Action.LEFT_CLICK_BLOCK)
            mechanic.runEvents(player, action, baseEntity);
        else
            new OraxenFurnitureInteractEvent(mechanic, baseEntity, player, event.getItem(), hand,
                    block, event.getBlockFace()).callEvent();
    }

    /** Right clicks must come from the main hand; left clicks report the main hand or no hand at all. */
    private static boolean isMainHandBlockClick(Action action, EquipmentSlot hand) {
        return switch (action) {
            case RIGHT_CLICK_BLOCK -> hand == EquipmentSlot.HAND;
            case LEFT_CLICK_BLOCK -> hand == null || hand == EquipmentSlot.HAND;
            default -> false;
        };
    }

    /** Runs the protection checks for a furniture barrier and cancels the click when BlockLocker denies it. */
    private static boolean canInteractWithBarrier(PlayerInteractEvent event, Player player, Block block) {
        if (!AntiGriefLib.canInteract(player, block.getLocation()))
            return false;
        if (BlockLockerCompatibility.canInteract(player, block))
            return true;
        event.setCancelled(true);
        return false;
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onPlayerAttackFurniture(PrePlayerAttackEntityEvent event) {
        if (!FurnitureFactory.isEnabled()) return;
        Entity entity = event.getAttacked();
        if (FurnitureMechanic.isSolidHitbox(entity)) {
            if (!event.isCancelled()) onSolidHitboxAttack(event, entity);
            return;
        }
        if (event.isCancelled() && !(entity instanceof Interaction)) return;
        Player player = event.getPlayer();
        FurnitureMechanic mechanic = OraxenFurniture.getFurnitureMechanic(entity);
        if (mechanic == null || !AntiGriefLib.canInteract(player, entity.getLocation())) return;

        Entity baseEntity = mechanic.getBaseEntity(entity);
        if (!BlockLockerCompatibility.canInteract(player,
                blockLockerBlock(mechanic, baseEntity, entity.getLocation().getBlock()), mechanic)) return;
        mechanic.runEvents(player, Action.LEFT_CLICK_BLOCK, baseEntity);
    }

    private void onSolidHitboxAttack(PrePlayerAttackEntityEvent event, Entity hitbox) {
        event.setCancelled(true);
        Player player = event.getPlayer();
        FurnitureMechanic mechanic = OraxenFurniture.getFurnitureMechanic(hitbox);
        if (mechanic == null) {
            if (AntiGriefLib.canBreak(player, hitbox.getLocation())) OraxenFurniture.remove(hitbox, player);
            return;
        }
        Entity baseEntity = mechanic.getBaseEntity(hitbox);
        if (baseEntity == null || !Bukkit.isOwnedByCurrentRegion(baseEntity)) return;
        if (!BlockLockerCompatibility.canInteract(player,
                blockLockerBlock(mechanic, baseEntity, hitbox.getLocation().getBlock()), mechanic)) return;
        if (AntiGriefLib.canInteract(player, hitbox.getLocation()))
            mechanic.runEvents(player, Action.LEFT_CLICK_BLOCK, baseEntity);
        if (!mechanic.isBreakable() || !AntiGriefLib.canBreak(player, baseEntity.getLocation())) return;
        OraxenFurnitureBreakEvent breakEvent = new OraxenFurnitureBreakEvent(mechanic, baseEntity, player,
                baseEntity.getLocation().getBlock());
        if (breakEvent.callEvent()) OraxenFurniture.remove(baseEntity, player, breakEvent.getDrop());
    }

    private Block blockLockerBlock(FurnitureMechanic mechanic, Entity baseEntity, Block fallback) {
        if (baseEntity == null || !mechanic.hasBarriers(baseEntity)) return fallback;

        List<BlockLocation> barriers = mechanic.getBarriers(baseEntity);
        if (barriers.isEmpty()) return fallback;

        Location rootLocation = BlockHelpers.toCenterBlockLocation(baseEntity.getLocation());
        return mechanic.getLocations(FurnitureMechanic.getFurnitureYaw(baseEntity), rootLocation, barriers).get(0).getBlock();
    }

    @EventHandler(priority = EventPriority.NORMAL, ignoreCancelled = true)
    public void onFurnitureInteract(OraxenFurnitureInteractEvent event) {
        if (!FurnitureFactory.isEnabled()) return;
        Player player = event.getPlayer();
        FurnitureMechanic mechanic = event.getMechanic();
        Block block = event.getBlock();
        Entity baseEntity = event.getBaseEntity();
        Entity interactionEntity = event.getInteractionEntity();
        PersistentDataContainer pdc = block != null ? BlockHelpers.getPDC(block)
                : interactionEntity != null ? interactionEntity.getPersistentDataContainer() : baseEntity.getPersistentDataContainer();

        if (event.getHand() == EquipmentSlot.HAND)
            mechanic.runEvents(player, Action.RIGHT_CLICK_BLOCK, baseEntity);

        if (mechanic.isStorage()) {
            StorageMechanic storage = mechanic.getStorage();
            switch (storage.getStorageType()) {
                case STORAGE, SHULKER -> storage.openStorage(baseEntity, player);
                case PERSONAL -> storage.openPersonalStorage(player, baseEntity.getLocation(), baseEntity);
                case DISPOSAL -> storage.openDisposal(player, baseEntity.getLocation(), baseEntity);
                case ENDERCHEST -> player.openInventory(player.getEnderChest());
            }
        }

        if (mechanic.hasBeds() && !(player.isSneaking() && mechanic.isRotatable()))
            FurnitureBeds.lieDown(player, baseEntity, mechanic,
                    block != null ? block.getLocation().toCenterLocation() : player.getLocation());
        else if (mechanic.hasSeat() && pdc != null && mechanic.isRotatable()) {
            if (!player.isSneaking())
                FurnitureMechanic.sitOnSeat(pdc, player, baseEntity);
            else
                mechanic.rotateFurniture(baseEntity);
        } else if (mechanic.hasSeat() && pdc != null)
            FurnitureMechanic.sitOnSeat(pdc, player, baseEntity);
        else if (mechanic.isRotatable())
            mechanic.rotateFurniture(baseEntity);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onMiddleClick(final InventoryCreativeEvent event) {
        if (!FurnitureFactory.isEnabled()) return;
        final Player player = (Player) event.getInventory().getHolder();
        if (event.getClickedInventory() == null || player == null)
            return;
        if (event.getClick() != ClickType.CREATIVE)
            return;
        if (event.getSlotType() != InventoryType.SlotType.QUICKBAR)
            return;
        if (event.getCursor().getType() != Material.BARRIER)
            return;

        final RayTraceResult rayTraceResult = player.rayTraceBlocks(8.0);
        FurnitureMechanic mechanic = rayTraceResult != null
                ? OraxenFurniture.getFurnitureMechanic(rayTraceResult.getHitBlock())
                : null;
        if (mechanic == null)
            return;

        ItemStack item = OraxenItems.getItemById(mechanic.getItemID()).build();
        for (int i = 0; i <= 8; i++) {
            if (Objects.equals(OraxenItems.getIdByItem(player.getInventory().getItem(i)), mechanic.getItemID())) {
                player.getInventory().setHeldItemSlot(i);
                event.setCancelled(true);
                return;
            }
        }
        event.getView().setCursor(item);
    }

    @EventHandler
    public void onPlayerQuitEvent(final PlayerQuitEvent event) {
        if (!FurnitureFactory.isEnabled()) return;
        final Player player = event.getPlayer();
        if (OraxenFurniture.isFurniture(player.getVehicle()))
            player.leaveVehicle();
    }
}
