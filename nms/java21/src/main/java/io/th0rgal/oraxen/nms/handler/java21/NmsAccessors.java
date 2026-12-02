package io.th0rgal.oraxen.nms.handler.java21;

import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.common.ClientboundUpdateTagsPacket;
import net.minecraft.network.protocol.game.ClientboundPlayerInfoUpdatePacket;
import net.minecraft.network.protocol.game.ClientboundSetPlayerTeamPacket;
import net.minecraft.network.protocol.game.ServerboundUseItemOnPacket;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.tags.TagKey;
import net.minecraft.tags.TagNetworkSerialization;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.JukeboxSong;
import net.minecraft.world.item.crafting.display.SlotDisplay;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.scores.PlayerTeam;
import net.minecraft.world.scores.Scoreboard;
import org.bukkit.NamespacedKey;
import org.bukkit.craftbukkit.inventory.CraftItemStack;
import org.bukkit.craftbukkit.util.CraftNamespacedKey;
import org.bukkit.inventory.ItemStack;

import java.lang.reflect.Method;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.UnaryOperator;

/**
 * Version-specific calls used by the shared handler sources in {@code nms/shared}.
 * This implementation targets Paper 1.20.x through 1.21.11.
 */
final class NmsAccessors {

    // Paper 1.21.11 renamed ResourceLocation to Identifier, so the runtime type differs within this module's range.
    private static final Class<?> identifierClass = identifierClass();
    private static final Method parseIdentifier;
    private static final Method identifierNamespace;
    private static final Method identifierPath;
    private static final Method tagKeyLocationMethod;
    private static final Method resourceKeyLocationMethod;
    private static final Method registryOptional;
    private static final Method registryValue;
    private static final Method soundEventLocation;
    private static final Method createVariableRangeEvent;
    private static final Method tagKeysMethod = findTagKeysMethod();

    static {
        try {
            parseIdentifier = identifierClass.getMethod("parse", String.class);
            identifierNamespace = identifierClass.getMethod("getNamespace");
            identifierPath = identifierClass.getMethod("getPath");
            tagKeyLocationMethod = TagKey.class.getMethod("location");
            resourceKeyLocationMethod = resolveResourceKeyLocationMethod(ResourceKey.class, identifierClass);
            registryOptional = Registry.class.getMethod("getOptional", identifierClass);
            registryValue = Registry.class.getMethod("getValue", identifierClass);
            soundEventLocation = SoundEvent.class.getMethod("location");
            createVariableRangeEvent = SoundEvent.class.getMethod("createVariableRangeEvent", identifierClass);
        } catch (NoSuchMethodException error) {
            throw new ExceptionInInitializerError(error);
        }
    }

    private NmsAccessors() {
    }

    private static Class<?> identifierClass() {
        try {
            return Class.forName("net.minecraft.resources.Identifier");
        } catch (ClassNotFoundException ignored) {
            try {
                return Class.forName("net.minecraft.resources.ResourceLocation");
            } catch (ClassNotFoundException error) {
                throw new ExceptionInInitializerError(error);
            }
        }
    }

    static Method resolveResourceKeyLocationMethod(Class<?> resourceKeyClass, Class<?> resourceLocationClass)
            throws NoSuchMethodException {
        return resourceKeyClass.getMethod(
                resourceLocationClass.getSimpleName().equals("Identifier") ? "identifier" : "location");
    }

    private static Method findTagKeysMethod() {
        for (String methodName : List.of("keySet", "getAllKeys")) {
            try {
                return CompoundTag.class.getMethod(methodName);
            } catch (NoSuchMethodException ignored) {
                // CompoundTag renamed this method between 1.21.4 and 1.21.5.
            }
        }
        return null;
    }

    @SuppressWarnings("unchecked")
    static Set<String> tagKeys(CompoundTag tag) {
        if (tagKeysMethod == null) throw new IllegalStateException("Could not find a CompoundTag key iterator");
        try {
            return (Set<String>) tagKeysMethod.invoke(tag);
        } catch (ReflectiveOperationException exception) {
            throw new IllegalStateException("Could not read custom item data keys", exception);
        }
    }

    static Map<ResourceKey<? extends Registry<?>>, TagNetworkSerialization.NetworkPayload> packetTags(
            ClientboundUpdateTagsPacket packet) {
        return packet.getTags();
    }

    static BlockHitResult useItemOnHitResult(ServerboundUseItemOnPacket packet) {
        return packet.getHitResult();
    }

    static int useItemOnSequence(ServerboundUseItemOnPacket packet) {
        return packet.getSequence();
    }

    /**
     * Gets a tag key's runtime identifier without linking against its version-specific return type.
     */
    static Object tagLocation(TagKey<?> tagKey) {
        try {
            return tagKeyLocationMethod.invoke(tagKey);
        } catch (Exception error) {
            throw new RuntimeException("Failed to get tag key location", error);
        }
    }

    static Object resourceKeyLocation(Object key) {
        try {
            return resourceKeyLocationMethod.invoke(key);
        } catch (ReflectiveOperationException error) {
            throw new RuntimeException("Failed to get resource key location", error);
        }
    }

    private static Object identifier(String id) throws ReflectiveOperationException {
        return parseIdentifier.invoke(null, id);
    }

    @SuppressWarnings("unchecked")
    static Optional<DataComponentType<?>> dataComponentType(String id) throws ReflectiveOperationException {
        return (Optional<DataComponentType<?>>) registryOptional.invoke(BuiltInRegistries.DATA_COMPONENT_TYPE, identifier(id));
    }

    static EntityType<?> entityType(String id) throws ReflectiveOperationException {
        return (EntityType<?>) registryValue.invoke(BuiltInRegistries.ENTITY_TYPE, identifier(id));
    }

    static SoundEvent createSoundEvent(String id) throws ReflectiveOperationException {
        return (SoundEvent) createVariableRangeEvent.invoke(null, identifier(id));
    }

    /**
     * Gets the path of a vanilla sound, or an empty string for sounds outside the minecraft namespace.
     */
    static String vanillaSoundPath(SoundEvent sound) throws ReflectiveOperationException {
        Object location = soundEventLocation.invoke(sound);
        return "minecraft".equals(identifierNamespace.invoke(location)) ? (String) identifierPath.invoke(location) : "";
    }

    static NamespacedKey recipeKey(ResourceKey<?> key) {
        return CraftNamespacedKey.fromString(resourceKeyLocation(key).toString());
    }

    static SlotDisplay stackDisplay(ItemStack item) {
        return new SlotDisplay.ItemStackSlotDisplay(CraftItemStack.asNMSCopy(item));
    }

    static ItemStack asBukkitCopy(net.minecraft.world.item.ItemStack nmsItem) {
        return CraftItemStack.asBukkitCopy(nmsItem);
    }

    static Optional<Holder<JukeboxSong>> jukeboxSong(ServerLevel level, net.minecraft.world.item.ItemStack nmsItem) {
        return JukeboxSong.fromStack(level.registryAccess(), nmsItem);
    }

    static ClientboundPlayerInfoUpdatePacket.Entry transformPlayerInfoEntry(
            ClientboundPlayerInfoUpdatePacket.Entry entry, UnaryOperator<Component> transform) {
        Component displayName = entry.displayName();
        if (displayName == null) return entry;
        Component transformed = transform.apply(displayName);
        if (transformed.equals(displayName)) return entry;
        return new ClientboundPlayerInfoUpdatePacket.Entry(entry.profileId(), entry.profile(), entry.listed(),
                entry.latency(), entry.gameMode(), transformed, entry.showHat(), entry.listOrder(), entry.chatSession());
    }

    static ClientboundSetPlayerTeamPacket transformPlayerTeam(ClientboundSetPlayerTeamPacket packet,
            UnaryOperator<Component> transform) {
        var parameters = packet.getParameters().orElse(null);
        if (parameters == null) return packet;

        PlayerTeam team = new PlayerTeam(new Scoreboard(), packet.getName());
        team.setDisplayName(transform.apply(parameters.getDisplayName()));
        team.setPlayerPrefix(transform.apply(parameters.getPlayerPrefix()));
        team.setPlayerSuffix(transform.apply(parameters.getPlayerSuffix()));
        team.setColor(parameters.getColor());
        team.setCollisionRule(teamParameterEnum(parameters, "getCollisionRule", net.minecraft.world.scores.Team.CollisionRule.class));
        team.setNameTagVisibility(teamParameterEnum(parameters, "getNametagVisibility", net.minecraft.world.scores.Team.Visibility.class));
        team.unpackOptions(parameters.getOptions());
        team.getPlayers().addAll(packet.getPlayers());
        return ClientboundSetPlayerTeamPacket.createAddOrModifyPacket(team,
                packet.getTeamAction() == ClientboundSetPlayerTeamPacket.Action.ADD);
    }


    /**
     * 1.21.4 serializes these team fields as Strings, while later 1.21.x versions
     * expose the enum directly in the packet parameters.
     */
    private static <T extends Enum<T>> T teamParameterEnum(Object parameters, String methodName, Class<T> enumClass) {
        try {
            Object value = parameters.getClass().getMethod(methodName).invoke(parameters);
            if (enumClass.isInstance(value)) return enumClass.cast(value);
            if (value instanceof String name) {
                Object parsed = enumClass.getMethod("byName", String.class).invoke(null, name);
                if (enumClass.isInstance(parsed)) return enumClass.cast(parsed);
            }
            throw new IllegalStateException("Unsupported team parameter value " + value);
        } catch (ReflectiveOperationException exception) {
            throw new IllegalStateException("Failed to read team parameter " + methodName, exception);
        }
    }

    static boolean advanceTimeWithoutEvent(org.bukkit.World world, long amount) {
        ServerLevel level = ((org.bukkit.craftbukkit.CraftWorld) world).getHandle();
        level.setDayTime(Math.max(level.getDayTime() + amount, 0L));
        return true;
    }
}
