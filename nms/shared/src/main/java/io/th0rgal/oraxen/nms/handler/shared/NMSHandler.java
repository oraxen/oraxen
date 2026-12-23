package io.th0rgal.oraxen.nms.handler.shared;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.JsonOps;
import io.netty.channel.ChannelDuplexHandler;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelPromise;
import io.papermc.paper.adventure.PaperAdventure;
import io.papermc.paper.configuration.GlobalConfiguration;
import io.papermc.paper.network.ChannelInitializeListenerHolder;
import io.th0rgal.oraxen.OraxenPlugin;
import io.th0rgal.oraxen.items.ItemBuilder;
import io.th0rgal.oraxen.mechanics.provided.gameplay.noteblock.NoteBlockMechanicFactory;
import io.th0rgal.oraxen.utils.BlockHelpers;
import io.th0rgal.oraxen.utils.SchedulerUtil;
import io.th0rgal.oraxen.utils.logs.Logs;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.ints.IntList;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.Connection;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.protocol.common.ClientboundUpdateTagsPacket;
import net.minecraft.network.protocol.game.*;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagNetworkSerialization;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.JukeboxSong;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.context.DirectionalPlaceContext;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.Container;
import net.minecraft.world.level.block.LevelEvent;
import net.minecraft.world.level.block.entity.CrafterBlockEntity;
import net.minecraft.world.level.block.entity.HopperBlockEntity;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.SoundCategory;
import org.bukkit.SoundGroup;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.BlockData;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.craftbukkit.CraftServer;
import org.bukkit.craftbukkit.CraftWorld;
import org.bukkit.craftbukkit.block.CraftBlock;
import org.bukkit.craftbukkit.entity.CraftPlayer;
import org.bukkit.craftbukkit.inventory.CraftItemStack;
import org.bukkit.entity.Player;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.NotNull;
import org.joml.Vector3f;

import javax.annotation.Nullable;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedDeque;
import java.util.function.Supplier;

import static io.th0rgal.oraxen.nms.NMSHandler.normalizeComponentKey;

public class NMSHandler implements io.th0rgal.oraxen.nms.NMSHandler {

    private static final String BUKKIT_VALUES = "PublicBukkitValues";

    @Override
    public boolean keepGhastStationary(org.bukkit.entity.Entity entity) {
        return GhastCollision.keepStationary(entity);
    }

    @Override
    public void trackFurnitureHitbox(org.bukkit.entity.Entity entity) {
        packetHandler.trackFurnitureHitbox(entity);
    }

    @Override
    public void untrackFurnitureHitbox(org.bukkit.entity.Entity entity) {
        packetHandler.untrackFurnitureHitbox(entity);
    }

    @Override
    public boolean showFurnitureBed(org.bukkit.entity.Player player, org.bukkit.Location head, float feetYaw) {
        return packetHandler.showFurnitureBed(player, head, feetYaw);
    }

    @Override
    public void hideFurnitureBed(org.bukkit.entity.Player player) {
        packetHandler.hideFurnitureBed(player);
    }

    @Override
    public void forgetFurnitureBed(int playerEntityId) {
        packetHandler.forgetFurnitureBed(playerEntityId);
    }

    @Override
    public boolean scheduleFurnitureBedCleanup(org.bukkit.entity.Entity entity, Runnable cleanup, Runnable retired) {
        return FurnitureBedPackets.scheduleCleanup(entity, cleanup, retired);
    }

    @Override
    public ItemStack insertItem(Block block, BlockFace side, ItemStack item) {
        ServerLevel level = ((CraftWorld) block.getWorld()).getHandle();
        Container container = HopperBlockEntity.getContainerAt(level, new BlockPos(block.getX(), block.getY(), block.getZ()));
        if (container == null) return item;
        Direction direction = CraftBlock.blockFaceToNotch(side);
        net.minecraft.world.item.ItemStack left = CraftItemStack.asNMSCopy(item);
        // Crafters take one item per insertion so their enabled slots fill evenly.
        if (container instanceof CrafterBlockEntity) {
            while (!left.isEmpty() && HopperBlockEntity.addItem(null, container, left.copyWithCount(1), direction).isEmpty())
                left.shrink(1);
        } else left = HopperBlockEntity.addItem(null, container, left, direction);
        return NmsAccessors.asBukkitCopy(left);
    }

    @Override
    public boolean advanceTimeWithoutEvent(World world, long amount) {
        return NmsAccessors.advanceTimeWithoutEvent(world, amount);
    }

    private final PacketHandler packetHandler;
    private final NamespacedKey mineableTagKey;
    private final NamespacedKey blockPredictionKey;
    private static final Map<io.netty.channel.Channel, Deque<PendingBlockChange>> pendingBlockChanges = new ConcurrentHashMap<>();

    private record PendingBlockChange(int sequence, int x, int y, int z, boolean placement) {
    }

    public NMSHandler() {
        this.packetHandler = new PacketHandler();
        this.mineableTagKey = NamespacedKey.fromString("mineable_with_key", OraxenPlugin.get());
        this.blockPredictionKey = NamespacedKey.fromString("block_prediction_key", OraxenPlugin.get());
        if (mineableTagKey != null && !ChannelInitializeListenerHolder.hasListener(mineableTagKey))
            ChannelInitializeListenerHolder.addListener(mineableTagKey,
                    channel -> installHandler(channel, mineableTagKey, this::createMineableTagHandler));

        // Track dig/place sequences separately so a pre-existing mineable-tag listener
        // cannot skip prediction settlement after reload.
        if (blockPredictionKey != null && !ChannelInitializeListenerHolder.hasListener(blockPredictionKey))
            ChannelInitializeListenerHolder.addListener(blockPredictionKey,
                    channel -> installHandler(channel, blockPredictionKey, this::createBlockPredictionHandler));

        // Players still online after a hot re-enable never pass through the channel initializer again
        for (Player player : org.bukkit.Bukkit.getOnlinePlayers()) {
            try {
                io.netty.channel.Channel channel = ((CraftPlayer) player).getHandle().connection.connection.channel;
                installHandler(channel, mineableTagKey, this::createMineableTagHandler);
                installHandler(channel, blockPredictionKey, this::createBlockPredictionHandler);
            } catch (RuntimeException ignored) {
                // The connection closed concurrently, it no longer needs the handlers
            }
        }
    }

    private ChannelDuplexHandler createMineableTagHandler() {
        return new ChannelDuplexHandler() {
            TagNetworkSerialization.NetworkPayload payload = createPayload();

            @Override
            public void write(ChannelHandlerContext ctx, Object msg, ChannelPromise promise) {
                if (msg instanceof ClientboundUpdateTagsPacket updateTagsPacket) {
                    Map<ResourceKey<? extends Registry<?>>, TagNetworkSerialization.NetworkPayload> tags = new HashMap<>(NmsAccessors.packetTags(updateTagsPacket));
                    if (payload != null
                            && NoteBlockMechanicFactory.isEnabled()
                            && NoteBlockMechanicFactory.getInstance().removeMineableTag())
                        tags.put(Registries.BLOCK, payload);
                    msg = new ClientboundUpdateTagsPacket(tags);
                }
                ctx.write(msg, promise);
            }
        };
    }

    private ChannelDuplexHandler createBlockPredictionHandler() {
        return new ChannelDuplexHandler() {
            @Override
            public void write(ChannelHandlerContext ctx, Object msg, ChannelPromise promise) {
                if (msg instanceof ClientboundBlockChangedAckPacket packet) {
                    final Deque<PendingBlockChange> pending = pendingBlockChanges.get(ctx.channel());
                    if (pending != null)
                        pending.removeIf(change -> change.sequence() <= packet.sequence());
                }
                ctx.write(msg, promise);
            }

            @Override
            public void channelRead(ChannelHandlerContext ctx, Object msg) throws Exception {
                // Bukkit block events do not expose the packet sequence. Retain the
                // position and operation so the matching prediction can be settled as
                // soon as its authoritative block states have been sent.
                final Deque<PendingBlockChange> pending =
                        pendingBlockChanges.computeIfAbsent(ctx.channel(), ignored -> new ConcurrentLinkedDeque<>());
                if (msg instanceof ServerboundUseItemOnPacket packet) {
                    final BlockPos pos = NmsAccessors.useItemOnHitResult(packet).getBlockPos();
                    pending.addLast(new PendingBlockChange(NmsAccessors.useItemOnSequence(packet), pos.getX(), pos.getY(), pos.getZ(), true));
                } else if (msg instanceof ServerboundPlayerActionPacket packet
                        && packet.getAction() == ServerboundPlayerActionPacket.Action.START_DESTROY_BLOCK) {
                    final BlockPos pos = packet.getPos();
                    pending.addLast(new PendingBlockChange(packet.getSequence(), pos.getX(), pos.getY(), pos.getZ(), false));
                }
                while (pending.size() > 16) pending.pollFirst();
                super.channelRead(ctx, msg);
            }

            @Override
            public void channelInactive(ChannelHandlerContext ctx) throws Exception {
                pendingBlockChanges.remove(ctx.channel());
                super.channelInactive(ctx);
            }
        };
    }

    private static void installHandler(io.netty.channel.Channel channel, NamespacedKey key,
                                       Supplier<ChannelDuplexHandler> handler) {
        if (key == null) return;
        try {
            if (channel.pipeline().get(key.asString()) == null)
                channel.pipeline().addBefore("packet_handler", key.asString(), handler.get());
        } catch (RuntimeException ignored) {
            // The connection closed or installed the handler concurrently
        }
    }

    @Override
    public void acknowledgeBlockChanges(Player player, Location packetBlock, boolean placement) {
        final ServerPlayer serverPlayer = ((CraftPlayer) player).getHandle();
        final Connection connection = serverPlayer.connection.connection;
        final Deque<PendingBlockChange> pending = pendingBlockChanges.get(connection.channel);
        if (pending == null) return;

        PendingBlockChange matched = null;
        for (final PendingBlockChange change : pending) {
            if (change.placement() == placement && change.x() == packetBlock.getBlockX()
                    && change.y() == packetBlock.getBlockY() && change.z() == packetBlock.getBlockZ()) {
                matched = change;
                break;
            }
        }
        if (matched == null) return;

        final int sequence = matched.sequence();
        pending.removeIf(change -> change.sequence() <= sequence);
        SchedulerUtil.runOnOwningThread(player, () ->
                ((CraftPlayer) player).getHandle().connection.send(new ClientboundBlockChangedAckPacket(sequence)));
    }

    @Override
    public boolean supportsNativePacketHandling() {
        return true;
    }

    @Override
    public void formatInventoryTitles(boolean enabled) {
        packetHandler.formatInventoryTitles(enabled);
    }

    @Override
    public void formatTitles(boolean enabled) {
        packetHandler.formatTitles(enabled);
    }

    @Override
    public void hideScoreboardNumbers(boolean enabled) {
        packetHandler.hideScoreboardNumbers(enabled);
    }

    @Override
    public void shutdown() {
        // Unregister the listeners before touching any channel: they keep this plugin's
        // classloader alive, so a failing channel must not skip their removal.
        if (mineableTagKey != null) ChannelInitializeListenerHolder.removeListener(mineableTagKey);
        if (blockPredictionKey != null) ChannelInitializeListenerHolder.removeListener(blockPredictionKey);
        try {
            packetHandler.shutdown();
        } finally {
            for (Player player : org.bukkit.Bukkit.getOnlinePlayers()) {
                removeHandler(player, mineableTagKey);
                removeHandler(player, blockPredictionKey);
            }
            pendingBlockChanges.clear();
        }
    }

    private static void removeHandler(Player player, NamespacedKey key) {
        if (key == null) return;
        try {
            io.netty.channel.Channel channel = ((CraftPlayer) player).getHandle().connection.connection.channel;
            if (channel.pipeline().get(key.asString()) != null)
                channel.pipeline().remove(key.asString());
        } catch (RuntimeException ignored) {
            // A closing channel may drop the handler between get and remove; keep cleaning the others
        }
    }

    @Override
    public boolean tripwireUpdatesDisabled() {
        return GlobalConfiguration.get().blockUpdates.disableTripwireUpdates;
    }

    @Override
    public boolean noteblockUpdatesDisabled() {
        return GlobalConfiguration.get().blockUpdates.disableNoteblockUpdates;
    }

    @Override
    public boolean chorusPlantUpdatesDisabled() {
        return GlobalConfiguration.get().blockUpdates.disableChorusPlantUpdates;
    }

    @Override
    /* This method copies custom NBT data from one item to another */
    public ItemStack copyItemNBTTags(@NotNull ItemStack oldItem, @NotNull ItemStack newItem) {
        net.minecraft.world.item.ItemStack newNmsItem = CraftItemStack.asNMSCopy(newItem);
        net.minecraft.world.item.ItemStack oldItemStack = CraftItemStack.asNMSCopy(oldItem);
        // Gets data component's nbt data.
        DataComponentType<CustomData> type = DataComponents.CUSTOM_DATA;
        CustomData oldData = oldItemStack.getComponents().get(type);
        CustomData newData = newNmsItem.getComponents().get(type);

        if (oldData == null)
            return newItem;
        CompoundTag oldTag = oldData.copyTag();
        CompoundTag newTag = newData != null ? newData.copyTag() : new CompoundTag();

        for (String key : NmsAccessors.tagKeys(oldTag)) {
            if (!vanillaKeys.contains(key) && !newTag.contains(key))
                newTag.put(key, oldTag.get(key));
        }

        newNmsItem.set(type, CustomData.of(newTag));
        return NmsAccessors.asBukkitCopy(newNmsItem);
    }

    @Override
    @Nullable
    public BlockData correctBlockStates(Player player, EquipmentSlot slot, ItemStack itemStack) {
        InteractionHand hand = slot == EquipmentSlot.HAND ? InteractionHand.MAIN_HAND : InteractionHand.OFF_HAND;
        net.minecraft.world.item.ItemStack nmsStack = CraftItemStack.asNMSCopy(itemStack);
        ServerPlayer serverPlayer = ((CraftPlayer) player).getHandle();
        // Cast to Entity so bytecode targets Entity#level(): Level instead of ServerPlayer's 1.21.6+ covariant override.
        Level level = ((Entity) serverPlayer).level();
        BlockHitResult hitResult = getPlayerPOVHitResult(level, serverPlayer, ClipContext.Fluid.NONE);
        BlockPlaceContext placeContext = new BlockPlaceContext(new UseOnContext(serverPlayer, hand, hitResult));

        if (!(nmsStack.getItem() instanceof BlockItem blockItem)) {
            nmsStack.getItem().useOn(new UseOnContext(serverPlayer, hand, hitResult));
            if (!player.isSneaking())
                serverPlayer.gameMode.useItem(serverPlayer, level, nmsStack, hand);
            return null;
        }

        // Shulker-Boxes are DirectionalPlace based unlike other directional-blocks
        if (org.bukkit.Tag.SHULKER_BOXES.isTagged(itemStack.getType())) {
            placeContext = new DirectionalPlaceContext(level, hitResult.getBlockPos(),
                    hitResult.getDirection(), nmsStack, hitResult.getDirection().getOpposite());
        }

        InteractionResult result = blockItem.place(placeContext);
        if (result == InteractionResult.FAIL)
            return null;
        if (player.getGameMode() != org.bukkit.GameMode.CREATIVE)
            itemStack.setAmount(placeContext.getItemInHand().getCount());
        World world = player.getWorld();
        BlockPos placedPos = placeContext.getClickedPos();

        if (!player.isSneaking()) {
            Block block = world.getBlockAt(placedPos.getX(), placedPos.getY(), placedPos.getZ());
            SoundGroup sound = block.getBlockData().getSoundGroup();

            world.playSound(
                    BlockHelpers.toCenterBlockLocation(block.getLocation()), sound.getPlaceSound(),
                    SoundCategory.BLOCKS, (sound.getVolume() + 1.0F) / 2.0F, sound.getPitch() * 0.8F);
        }

        return world.getBlockAt(placedPos.getX(), placedPos.getY(), placedPos.getZ()).getBlockData();
    }

    public BlockHitResult getPlayerPOVHitResult(Level world, net.minecraft.world.entity.player.Player player,
            ClipContext.Fluid fluidHandling) {
        float f = player.getXRot();
        float g = player.getYRot();
        Vec3 vec3 = player.getEyePosition();
        float h = Mth.cos(-g * ((float) Math.PI / 180F) - (float) Math.PI);
        float i = Mth.sin(-g * ((float) Math.PI / 180F) - (float) Math.PI);
        float j = -Mth.cos(-f * ((float) Math.PI / 180F));
        float k = Mth.sin(-f * ((float) Math.PI / 180F));
        float l = i * j;
        float n = h * j;
        double d = 5.0D;
        Vec3 vec32 = vec3.add((double) l * d, (double) k * d, (double) n * d);
        return world.clip(new ClipContext(vec3, vec32, ClipContext.Block.OUTLINE, fluidHandling, player));
    }

    private TagNetworkSerialization.NetworkPayload createPayload() {
        Constructor<?> constructor = Arrays
                .stream(TagNetworkSerialization.NetworkPayload.class.getDeclaredConstructors()).findFirst()
                .orElse(null);
        if (constructor == null)
            return null;
        constructor.setAccessible(true);
        try {
            return (TagNetworkSerialization.NetworkPayload) constructor.newInstance(tagRegistryMap);
        } catch (InstantiationException | IllegalAccessException | InvocationTargetException e) {
            Logs.debug(e);
        }
        return null;
    }

    // Use Object as key type to support both ResourceLocation and Identifier
    // (renamed across mapping generations before/into 26.x).
    private final Map<Object, IntList> tagRegistryMap = createTagRegistryMap();

    private Map<Object, IntList> createTagRegistryMap() {
        return BuiltInRegistries.BLOCK.getTags().map(named -> {
            IntArrayList list = new IntArrayList(named.size());
            Object location = NmsAccessors.tagLocation(named.key());
            if (location.equals(NmsAccessors.tagLocation(BlockTags.MINEABLE_WITH_AXE))) {
                named.stream()
                        .filter(block -> !block.value().getDescriptionId().endsWith("note_block"))
                        .forEach(block -> list.add(BuiltInRegistries.BLOCK.getId(block.value())));
            } else {
                named.forEach(block -> list.add(BuiltInRegistries.BLOCK.getId(block.value())));
            }
            return Map.of(location, (IntList) list);
        }).collect(HashMap::new, Map::putAll, Map::putAll);
    }

    @Override
    public boolean setComponent(ItemBuilder item, String componentKey, Object component) {
        String key = normalizeComponentKey(componentKey);
        try {
            DataComponentType<?> type = componentType(key);
            if (type == null) return false;
            var registryAccess = ((CraftServer) Bukkit.getServer()).getServer().registryAccess();
            var result = decodeComponent(type, component, registryAccess);
            if (result.isError()) {
                Logs.logWarning("Invalid component '" + key + "': " + result.error().orElseThrow().message());
                return false;
            }
            item.setComponent(key, result.result().orElseThrow());
            return true;
        } catch (ReflectiveOperationException | RuntimeException e) {
            Logs.logWarning("Failed to parse component '" + key + "'");
            Logs.debug(e);
            return false;
        }
    }

    private static DataComponentType<?> componentType(String key) throws ReflectiveOperationException {
        key = normalizeComponentKey(key);
        return NmsAccessors.dataComponentType(key.contains(":") ? key : "minecraft:" + key).orElse(null);
    }

    static <T> DataResult<T> decodeComponent(DataComponentType<T> type, Object value, RegistryAccess registries) {
        return type.codecOrThrow().parse(NmsAccessors.registryOps(JsonOps.INSTANCE, registries), yamlToJson(value));
    }

    static JsonElement yamlToJson(Object value) {
        if (value instanceof ConfigurationSection section) value = section.getValues(false);
        return switch (value) {
            case Map<?, ?> map -> {
                JsonObject json = new JsonObject();
                map.forEach((key, child) -> json.add(String.valueOf(key), yamlToJson(child)));
                yield json;
            }
            case List<?> list -> {
                JsonArray json = new JsonArray(list.size());
                list.forEach(child -> json.add(yamlToJson(child)));
                yield json;
            }
            case Number number -> new JsonPrimitive(number);
            case Boolean bool -> new JsonPrimitive(bool);
            case String text -> new JsonPrimitive(text);
            case null -> JsonNull.INSTANCE;
            default -> throw new IllegalArgumentException("Unsupported YAML value " + value.getClass().getSimpleName());
        };
    }

    @Override
    public ItemStack applyGenericComponents(ItemStack itemStack, Map<String, Object> components, Set<String> removals) {
        if (components.isEmpty() && removals.isEmpty()) return itemStack;

        net.minecraft.world.item.ItemStack nmsItem = CraftItemStack.asNMSCopy(itemStack);
        applyComponents(nmsItem, components, removals);
        return NmsAccessors.asBukkitCopy(nmsItem);
    }

    static void applyComponents(net.minecraft.world.item.ItemStack item, Map<String, Object> components, Set<String> removals) {
        for (var entry : components.entrySet()) {
            try {
                String key = normalizeComponentKey(entry.getKey());
                DataComponentType<?> type = componentType(key);
                if (type == null) continue;
                if (type == DataComponents.CUSTOM_DATA)
                    mergeCustomData(item, (CustomData) entry.getValue());
                else if (key.equals("tooltip_display"))
                    mergeTooltipDisplay(item, (TooltipDisplay) entry.getValue());
                else
                    setDecodedComponent(item, type, entry.getValue());
            } catch (ReflectiveOperationException | RuntimeException e) {
                Logs.logWarning("Failed to apply component '" + entry.getKey() + "'");
                Logs.debug(e);
            }
        }
        for (String key : removals) {
            try {
                DataComponentType<?> type = componentType(key);
                if (type == DataComponents.CUSTOM_DATA)
                    clearCustomData(item);
                else if (type != null)
                    item.remove(type);
            } catch (ReflectiveOperationException | RuntimeException e) {
                Logs.logWarning("Failed to remove component '" + key + "'");
                Logs.debug(e);
            }
        }
    }

    @SuppressWarnings("unchecked")
    private static <T> void setDecodedComponent(net.minecraft.world.item.ItemStack item, DataComponentType<T> type, Object value) {
        item.set(type, (T) value);
    }

    private static void mergeCustomData(net.minecraft.world.item.ItemStack item, CustomData configured) {
        CompoundTag merged = item.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag();
        CompoundTag additions = configured.copyTag();
        for (String key : NmsAccessors.tagKeys(additions))
            if (!key.equals(BUKKIT_VALUES))
                merged.put(key, additions.get(key));
        CustomData.set(DataComponents.CUSTOM_DATA, item, merged);
    }

    private static void clearCustomData(net.minecraft.world.item.ItemStack item) {
        CustomData existing = item.get(DataComponents.CUSTOM_DATA);
        if (existing == null) return;
        CompoundTag kept = new CompoundTag();
        var bukkitValues = existing.copyTag().get(BUKKIT_VALUES);
        if (bukkitValues != null) kept.put(BUKKIT_VALUES, bukkitValues);
        CustomData.set(DataComponents.CUSTOM_DATA, item, kept);
    }

    private static void mergeTooltipDisplay(net.minecraft.world.item.ItemStack item, TooltipDisplay configured) {
        TooltipDisplay existing = item.get(DataComponents.TOOLTIP_DISPLAY);
        if (existing != null)
            for (DataComponentType<?> hidden : existing.hiddenComponents())
                configured = configured.withHidden(hidden, true);
        item.set(DataComponents.TOOLTIP_DISPLAY, configured);
    }

    @Override
    public boolean supportsJukeboxPlaying() {
        return true;
    }

    @Override
    public void playJukeBoxSong(Location location, ItemStack itemStack) {
        if (location == null || location.getWorld() == null) return;
        ServerLevel level = ((CraftWorld) location.getWorld()).getHandle().getLevel();
        net.minecraft.world.item.ItemStack nmsItem = CraftItemStack.asNMSCopy(itemStack);
        Optional<Holder<JukeboxSong>> optional = NmsAccessors.jukeboxSong(level, nmsItem);
        if (!optional.isPresent())
            return; // should never happen if the itemstack has the jukeboxPlayable component
        int id = level.registryAccess().lookupOrThrow(Registries.JUKEBOX_SONG).getId(optional.get().value());
        level.levelEvent(null, LevelEvent.SOUND_PLAY_JUKEBOX_SONG,
                new BlockPos(location.getBlockX(), location.getBlockY(), location.getBlockZ()), id);
    }

    // ============ Backpack Cosmetic Packet Methods ============

    private static EntityType<?> getEntityType(String entityId) {
        try {
            return NmsAccessors.entityType(entityId);
        } catch (Exception e) {
            throw new IllegalStateException("Could not resolve entity type: " + entityId, e);
        }
    }

    @Override
    public void spawnBackpackArmorStand(Player viewer, int entityId, Location location, ItemStack displayItem, boolean small) {
        ServerPlayer serverPlayer = ((CraftPlayer) viewer).getHandle();
        Connection connection = serverPlayer.connection.connection;

        // Debug: Logs.logSuccess("[Backpack] Spawning armor stand for " + viewer.getName() + " at " + location + " (entityId: " + entityId + ")");

        // Create spawn packet for armor stand
        UUID uuid = UUID.randomUUID();
        double x = location.getX();
        double y = location.getY();
        double z = location.getZ();
        float yaw = location.getYaw();
        float pitch = location.getPitch();

        // Spawn entity packet
        ClientboundAddEntityPacket spawnPacket = new ClientboundAddEntityPacket(
                entityId,
                uuid,
                x, y, z,
                pitch, yaw,
                getEntityType("minecraft:armor_stand"),
                0, // data
                Vec3.ZERO,
                0.0 // head yaw
        );
        connection.send(spawnPacket);

        // Set entity metadata (invisible, small - NO marker flag so equipment renders)
        List<SynchedEntityData.DataValue<?>> metadata = new ArrayList<>();

        // Byte flags at index 0: 0x20 = invisible (armor stand body invisible, equipment still renders)
        metadata.add(SynchedEntityData.DataValue.create(
                new EntityDataAccessor<>(0, EntityDataSerializers.BYTE),
                (byte) 0x20  // Invisible - only equipment renders
        ));

        // Armor stand flags at index 15: 0x01 = small (NO marker flag - marker prevents equipment rendering)
        byte armorStandFlags = (byte) (small ? 0x01 : 0x00);
        // Don't set marker flag (0x10) - it prevents equipment from rendering
        metadata.add(SynchedEntityData.DataValue.create(
                new EntityDataAccessor<>(15, EntityDataSerializers.BYTE),
                armorStandFlags
        ));

        ClientboundSetEntityDataPacket metadataPacket = new ClientboundSetEntityDataPacket(entityId, metadata);
        connection.send(metadataPacket);

        // Set equipment - use HEAD slot to display the item as a head decoration
        // This renders the item model on top of the armor stand
        if (displayItem != null && !displayItem.getType().isAir()) {
            net.minecraft.world.item.ItemStack nmsItem = CraftItemStack.asNMSCopy(displayItem);
            List<com.mojang.datafixers.util.Pair<net.minecraft.world.entity.EquipmentSlot, net.minecraft.world.item.ItemStack>> equipment = new ArrayList<>();
            // Set item in head slot - renders as a floating item on the armor stand
            equipment.add(new com.mojang.datafixers.util.Pair<>(
                    net.minecraft.world.entity.EquipmentSlot.HEAD,
                    nmsItem
            ));
            ClientboundSetEquipmentPacket equipmentPacket = new ClientboundSetEquipmentPacket(entityId, equipment);
            connection.send(equipmentPacket);
            // Debug: Logs.logSuccess("[Backpack] Sent equipment packet with item in HEAD slot: " + displayItem.getType());
        }
    }

    @Override
    public void sendEntityHeadRotation(Player viewer, int entityId, float yaw) {
        ServerPlayer serverPlayer = ((CraftPlayer) viewer).getHandle();
        Connection connection = serverPlayer.connection.connection;

        // Following HMCCosmetics approach: send BOTH rotation packets for proper rotation
        // "First person backpacks need both packets to rotate properly, otherwise they look off"

        // Convert yaw to protocol format (256 steps per rotation)
        byte protocolYaw = (byte) ((int) (yaw * 256.0F / 360.0F));

        // 1. Send entity body rotation packet (ClientboundMoveEntityPacket.Rot)
        connection.send(new ClientboundMoveEntityPacket.Rot(entityId, protocolYaw, (byte) 0, false));

        // 2. Send entity head rotation packet - write manually since we have a fake entity
        // Packet format: VarInt entityId, Byte headYaw
        io.netty.buffer.ByteBuf byteBuf = io.netty.buffer.Unpooled.buffer();
        try {
            FriendlyByteBuf buf = new FriendlyByteBuf(byteBuf);
            buf.writeVarInt(entityId);
            buf.writeByte(protocolYaw);

            // Create and send the packet using the registry
            ClientboundRotateHeadPacket headPacket = ClientboundRotateHeadPacket.STREAM_CODEC.decode(buf);
            connection.send(headPacket);
        } finally {
            byteBuf.release();
        }
    }

    @Override
    public void sendEntityDestroy(Player viewer, int... entityIds) {
        ServerPlayer serverPlayer = ((CraftPlayer) viewer).getHandle();
        Connection connection = serverPlayer.connection.connection;

        ClientboundRemoveEntitiesPacket destroyPacket = new ClientboundRemoveEntitiesPacket(entityIds);
        connection.send(destroyPacket);
    }

    @Override
    public void spawnTextDisplay(Player viewer, int entityId, UUID uuid, Location location) {
        ServerPlayer serverPlayer = ((CraftPlayer) viewer).getHandle();
        Connection connection = serverPlayer.connection.connection;
        connection.send(new ClientboundAddEntityPacket(
                entityId,
                uuid,
                location.getX(), location.getY(), location.getZ(),
                location.getPitch(), location.getYaw(),
                getEntityType("minecraft:text_display"),
                0,
                Vec3.ZERO,
                0.0
        ));
    }

    @Override
    public void sendTextDisplayMetadata(Player viewer, int entityId, net.kyori.adventure.text.Component text,
                                        Vector3f scale, byte billboard, float viewRange, int lineWidth,
                                        int backgroundArgb, byte textOpacity, byte flags) {
        ServerPlayer serverPlayer = ((CraftPlayer) viewer).getHandle();
        Connection connection = serverPlayer.connection.connection;
        List<SynchedEntityData.DataValue<?>> metadata = new ArrayList<>(9);
        metadata.add(SynchedEntityData.DataValue.create(
                new EntityDataAccessor<>(5, EntityDataSerializers.BOOLEAN), true));
        metadata.add(SynchedEntityData.DataValue.create(
                new EntityDataAccessor<>(12, EntityDataSerializers.VECTOR3), scale));
        metadata.add(SynchedEntityData.DataValue.create(
                new EntityDataAccessor<>(15, EntityDataSerializers.BYTE), billboard));
        metadata.add(SynchedEntityData.DataValue.create(
                new EntityDataAccessor<>(17, EntityDataSerializers.FLOAT), viewRange));
        metadata.add(SynchedEntityData.DataValue.create(
                new EntityDataAccessor<>(23, EntityDataSerializers.COMPONENT), PaperAdventure.asVanilla(text)));
        metadata.add(SynchedEntityData.DataValue.create(
                new EntityDataAccessor<>(24, EntityDataSerializers.INT), lineWidth));
        metadata.add(SynchedEntityData.DataValue.create(
                new EntityDataAccessor<>(25, EntityDataSerializers.INT), backgroundArgb));
        metadata.add(SynchedEntityData.DataValue.create(
                new EntityDataAccessor<>(26, EntityDataSerializers.BYTE), textOpacity));
        metadata.add(SynchedEntityData.DataValue.create(
                new EntityDataAccessor<>(27, EntityDataSerializers.BYTE), flags));
        connection.send(new ClientboundSetEntityDataPacket(entityId, metadata));
    }

    @Override
    public void sendMountPacket(Player viewer, int vehicleId, int... passengerIds) {
        ServerPlayer serverPlayer = ((CraftPlayer) viewer).getHandle();
        Connection connection = serverPlayer.connection.connection;

        // Create mount packet by writing to a buffer
        io.netty.buffer.ByteBuf byteBuf = io.netty.buffer.Unpooled.buffer();
        try {
            net.minecraft.network.FriendlyByteBuf buf = new net.minecraft.network.FriendlyByteBuf(byteBuf);

            // Write vehicle entity ID as VarInt
            buf.writeVarInt(vehicleId);

            // Write passenger count as VarInt
            buf.writeVarInt(passengerIds.length);

            // Write each passenger ID as VarInt
            for (int passengerId : passengerIds) {
                buf.writeVarInt(passengerId);
            }

            // Create packet using the buffer constructor
            ClientboundSetPassengersPacket mountPacket = ClientboundSetPassengersPacket.STREAM_CODEC.decode(buf);
            connection.send(mountPacket);
        } catch (Exception e) {
            Logs.logWarning("Failed to send mount packet: " + e.getMessage());
            Logs.debug(e);
        } finally {
            byteBuf.release();
        }
    }

}
