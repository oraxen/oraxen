package io.th0rgal.oraxen.mechanics.provided.gameplay.furniture;

import com.jeff_media.morepersistentdatatypes.DataType;
import com.ticxo.modelengine.api.ModelEngineAPI;
import com.ticxo.modelengine.api.model.ActiveModel;
import com.ticxo.modelengine.api.model.ModeledEntity;
import io.th0rgal.oraxen.OraxenPlugin;
import io.th0rgal.oraxen.api.OraxenFurniture;
import io.th0rgal.oraxen.api.OraxenItems;
import io.th0rgal.oraxen.compatibilities.provided.blocklocker.BlockLockerMechanic;
import io.th0rgal.oraxen.configs.AppearanceMode;
import io.th0rgal.oraxen.items.OraxenMeta;
import io.th0rgal.oraxen.mechanics.Mechanic;
import io.th0rgal.oraxen.items.ItemBuilder;
import io.th0rgal.oraxen.mechanics.MechanicFactory;
import io.th0rgal.oraxen.mechanics.provided.gameplay.block.BlockEvents;
import io.th0rgal.oraxen.mechanics.provided.gameplay.furniture.evolution.EvolvingFurniture;
import io.th0rgal.oraxen.mechanics.provided.gameplay.furniture.evolution.GrowthStage;
import io.th0rgal.oraxen.mechanics.provided.gameplay.furniture.jukebox.JukeboxBlock;
import io.th0rgal.oraxen.mechanics.provided.gameplay.furniture.text.FurnitureTextDefinition;
import io.th0rgal.oraxen.mechanics.provided.gameplay.furniture.text.FurnitureTextEntry;
import io.th0rgal.oraxen.mechanics.provided.gameplay.furniture.text.FurnitureTextPacketBridge;
import io.th0rgal.oraxen.mechanics.provided.gameplay.furniture.text.FurnitureTextRegistry;
import io.th0rgal.oraxen.mechanics.MechanicsManager;
import io.th0rgal.oraxen.mechanics.provided.gameplay.light.LightMechanic;
import io.th0rgal.oraxen.mechanics.provided.gameplay.limitedplacing.LimitedPlacing;
import io.th0rgal.oraxen.mechanics.provided.gameplay.storage.StorageMechanic;
import io.th0rgal.oraxen.mechanics.provided.gameplay.togglelight.ToggleLightMechanic;
import io.th0rgal.oraxen.mechanics.provided.gameplay.togglelight.ToggleLightMechanicFactory;
import io.th0rgal.oraxen.utils.*;
import io.th0rgal.oraxen.utils.VersionUtil;
import io.th0rgal.oraxen.utils.blocksounds.BlockSounds;
import io.th0rgal.oraxen.utils.drops.Drop;
import io.th0rgal.oraxen.utils.logs.Logs;
import net.kyori.adventure.text.Component;
import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.MemoryConfiguration;
import org.bukkit.entity.*;
import org.bukkit.event.block.Action;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.util.EulerAngle;
import org.bukkit.util.Transformation;
import org.bukkit.util.Vector;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaternionf;

import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;

public class FurnitureMechanic extends Mechanic {

    public static final NamespacedKey FURNITURE_KEY = new NamespacedKey(OraxenPlugin.get(), "furniture");
    public static final NamespacedKey BASE_ENTITY_KEY = new NamespacedKey(OraxenPlugin.get(), "base_entity");
    public static final NamespacedKey INTERACTION_KEY = new NamespacedKey(OraxenPlugin.get(), "interaction");
    public static final NamespacedKey INTERACTIONS_KEY = new NamespacedKey(OraxenPlugin.get(), "interactions");
    public static final NamespacedKey GHASTS_KEY = new NamespacedKey(OraxenPlugin.get(), "ghasts");
    public static final NamespacedKey SHULKERS_KEY = new NamespacedKey(OraxenPlugin.get(), "shulkers");
    public static final NamespacedKey HITBOX_OFFSET_KEY = new NamespacedKey(OraxenPlugin.get(), "hitbox_offset");
    public static final NamespacedKey MODELENGINE_KEY = new NamespacedKey(OraxenPlugin.get(), "modelengine");
    public static final NamespacedKey SEAT_KEY = new NamespacedKey(OraxenPlugin.get(), "seat");
    public static final NamespacedKey SEATS_KEY = new NamespacedKey(OraxenPlugin.get(), "seats");
    public static final NamespacedKey ROOT_KEY = new NamespacedKey(OraxenPlugin.get(), "root");
    public static final NamespacedKey ORIENTATION_KEY = new NamespacedKey(OraxenPlugin.get(), "orientation");
    public static final NamespacedKey EVOLUTION_KEY = new NamespacedKey(OraxenPlugin.get(), "evolution");
    public static final NamespacedKey STAGE_INDEX_KEY = new NamespacedKey(OraxenPlugin.get(), "stage_index");
    public static final NamespacedKey BARRIER_KEY = new NamespacedKey(OraxenPlugin.get(), "barriers");
    public static final NamespacedKey PLACEMENT_KEY = new NamespacedKey(OraxenPlugin.get(), "placement");
    private static final NamespacedKey MODEL_ROTATION_KEY = new NamespacedKey(OraxenPlugin.get(), "furniture_model_rotation");

    private final int hardness;
    private final boolean breakable;
    private final LimitedPlacing limitedPlacing;
    private final StorageMechanic storage;
    private final BlockSounds blockSounds;
    private final JukeboxBlock jukebox;
    public final boolean farmlandRequired;
    public final boolean farmblockRequired;
    private final List<BlockLocation> barriers;
    private final boolean hasSeat;
    private final List<FurnitureSeat> seats;
    private final Drop drop;
    private final EvolvingFurniture evolvingFurniture;
    private final List<GrowthStage> growthStages;  // NEW: Inline growth stages
    private final int initialStageIndex;           // NEW: Initial stage when placed
    private final LightMechanic light;
    private final List<FurnitureLight> furnitureLights;
    private final String modelEngineID;
    private final String placedItemId;
    private final FurnitureAppearance appearance;
    private final Map<String, FurnitureAppearance> eventAppearances = new LinkedHashMap<>();
    private float seatHeight;
    private final BlockEvents events;
    private FurnitureType furnitureType;
    private final EulerAngle modelRotation;
    private final DisplayEntityProperties displayEntityProperties;
    private final FurnitureHitbox hitbox;
    private final List<FurnitureHitbox> hitboxes;
    private final List<FurnitureGhastHitbox> ghasts;
    private final List<FurnitureShulkerHitbox> shulkers;
    private final List<FurnitureBed> beds;
    private final boolean isRotatable;
    private final boolean small;
    private final ArmorStandProperties armorStandProperties;
    private final BlockLockerMechanic blockLocker;
    private final RestrictedRotation restrictedRotation;
    private final List<FurnitureTextDefinition> textDefinitions;
    private final Map<PlacementSurface, NamespacedKey> placementModels;

    public record FurnitureHitbox(double offsetX, double offsetY, double offsetZ, float width, float height) {

        public FurnitureHitbox(float width, float height) {
            this(0, 0, 0, width, height);
        }

        public Vector offset() {
            return new Vector(offsetX, offsetY, offsetZ);
        }
    }

    public record FurnitureLight(BlockLocation offset, int lightLevel) {
    }

    public record FurnitureSeat(double offsetX, double offsetY, double offsetZ, @Nullable Float yaw) {

        public FurnitureSeat(double offsetX, double offsetY, double offsetZ) {
            this(offsetX, offsetY, offsetZ, null);
        }

        public Vector offset() {
            return new Vector(offsetX, offsetY, offsetZ);
        }

        Vector rotatedOffset(float furnitureYaw) {
            // Seat offsets use the same furniture-local coordinates as barrier offsets.
            float fixedAngle = 360f - furnitureYaw;
            double radians = Math.toRadians(fixedAngle);
            double rotatedX = Math.cos(radians) * offsetX - Math.sin(radians) * offsetZ;
            double rotatedZ = Math.sin(radians) * offsetX - Math.cos(radians) * offsetZ;
            if (fixedAngle % 180f > 1f) rotatedZ = -rotatedZ;
            return new Vector(rotatedX, offsetY, rotatedZ);
        }

        public float yaw(float fallbackYaw) {
            return yaw != null ? yaw : fallbackYaw;
        }

        public float rotatedYaw(float furnitureYaw) {
            if (yaw == null) return furnitureYaw;
            // Java's % keeps the sign of the dividend, so a negative furniture or seat yaw
            // would otherwise leave the result outside the [0, 360) range this class works in.
            float rotated = (yaw + furnitureYaw) % 360f;
            return rotated < 0f ? rotated + 360f : rotated;
        }
    }

    public enum RestrictedRotation {
        NONE, STRICT, VERY_STRICT;

        public static RestrictedRotation fromString(String string) {
            try {
                return RestrictedRotation.valueOf(string);
            } catch (IllegalArgumentException e) {
                Logs.logError("The restricted rotation <blue>" + string + "</blue> is invalid.");
                Logs.logError("The allowed values are <blue>" + Arrays.toString(RestrictedRotation.values()) + "</blue>");
                Logs.logWarning("Setting to STRICT");
                return STRICT;
            }
        }
    }

    public enum PlacementSurface {
        FLOOR, WALL, ROOF;

        static @Nullable PlacementSurface fromConfig(String key) {
            try {
                return valueOf(key.toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException e) {
                return null;
            }
        }
    }

    public enum FurnitureType {
        ITEM_FRAME, GLOW_ITEM_FRAME, DISPLAY_ENTITY, ARMOR_STAND;

        public static List<Class<? extends Entity>> furnitureEntityClasses() {
            return List.of(ItemFrame.class, GlowItemFrame.class, ArmorStand.class, ItemDisplay.class);
        }

        public static FurnitureType getType(String type) {
            try {
                return FurnitureType.valueOf(type);
            } catch (IllegalArgumentException e) {
                Logs.logError("The furniture type <blue>" + type + "</blue> in mechanics.yml is invalid.");
                Logs.logWarning("Using default DISPLAY_ENTITY", true);
                return DISPLAY_ENTITY;
            }
        }
    }

    @SuppressWarnings("unchecked")
    public FurnitureMechanic(MechanicFactory mechanicFactory, ConfigurationSection section) {
        super(mechanicFactory, section, itemBuilder -> itemBuilder.setCustomTag(FURNITURE_KEY, PersistentDataType.BYTE, (byte) 1));

        hardness = section.getInt("hardness", 1);
        placedItemId = section.getString("item", "");
        modelEngineID = section.getString("modelengine_id", null);
        farmlandRequired = section.getBoolean("farmland_required", false);
        farmblockRequired = section.getBoolean("farmblock_required", false);
        light = new LightMechanic(section);
        furnitureLights = parseFurnitureLights(section);
        restrictedRotation = RestrictedRotation.fromString(section.getString("restricted_rotation", "STRICT"));

        try {
            String defaultEntityType = Objects.requireNonNullElse(FurnitureFactory.defaultFurnitureType, FurnitureType.DISPLAY_ENTITY).name();
            furnitureType = FurnitureType.valueOf(section.getString("type", defaultEntityType));
        } catch (IllegalArgumentException e) {
            Logs.logError("The EntityType for the furniture item <blue>" + getItemID() + "</blue> is illegal.");
            Logs.logWarning("The allowed values are <gold>" + Arrays.stream(FurnitureType.values()).map(Enum::name).toList());
            Logs.logWarning("The type for the furniture item <blue>" + getItemID() + "</blue> was set to ITEM_FRAME.");
            furnitureType = FurnitureType.ITEM_FRAME;
        }

        if (furnitureType == FurnitureType.ITEM_FRAME || furnitureType == FurnitureType.GLOW_ITEM_FRAME) {
            if (section.contains("rotation"))
                Logs.logWarning("Ignoring rotation for the furniture item <blue>" + getItemID() + "</blue> because item frames do not support model rotation.");
            modelRotation = null;
        } else {
            Vector degrees = VectorUtils.readConfigVector(section, "rotation", false);
            modelRotation = degrees == null ? null : new EulerAngle(Math.toRadians(degrees.getX()),
                    Math.toRadians(degrees.getY()), Math.toRadians(degrees.getZ()));
        }

        boolean smallFromConfig = section.contains("small");
        ConfigurationSection properties = section.getConfigurationSection("properties");
        armorStandProperties = furnitureType == FurnitureType.ARMOR_STAND && properties != null
                ? new ArmorStandProperties(properties) : new ArmorStandProperties();
        ConfigurationSection appearanceSection = section.getConfigurationSection("appearance");
        appearance = appearanceSection != null ? new FurnitureAppearance(getItemID(), appearanceSection,
                armorStandProperties.hasScale() ? armorStandProperties.getScale() : null) : null;
        boolean resolvedSmall = section.getBoolean("small", furnitureType == FurnitureType.ARMOR_STAND);
        if (furnitureType == FurnitureType.ARMOR_STAND && !smallFromConfig && armorStandProperties.hasScale())
            resolvedSmall = armorStandProperties.hintSmallFromScale();
        small = resolvedSmall;

        section.set("type", furnitureType.name());

        displayEntityProperties = furnitureType == FurnitureType.DISPLAY_ENTITY && properties != null
                ? new DisplayEntityProperties(properties, getItemID()) : new DisplayEntityProperties();

        barriers = parseBarriers(section);

        hitboxes = parseHitboxes(section);
        hitbox = hitboxes.isEmpty() ? null : hitboxes.get(0);
        ghasts = parseOffsets(section, "ghasts", "1.21.6", "ghast hitbox", "ghast hitboxes",
                FurnitureGhastHitbox::parse, "'<x>,<y>,<z> <scale>' with a scale between 0.0625 and 1.");
        shulkers = parseOffsets(section, "shulkers", "1.21.2", "shulker hitbox", "shulker hitboxes",
                FurnitureShulkerHitbox::parse, "'<x>,<y>,<z> <scale> [peek] [direction]' with a scale between 0.0625 and 3,"
                        + " a peek between 0 and 100 and a direction of UP, DOWN, NORTH, EAST, SOUTH or WEST.");
        beds = parseOffsets(section, "beds", "1.21.2", "bed", "beds", FurnitureBed::parse,
                "'<x>,<y>,<z> [skip_night] [reset_phantoms] [night_only] [set_respawn]'"
                        + " where each option is true or false.");

        seats = parseSeats(section);
        hasSeat = !seats.isEmpty();

        ConfigurationSection dropSection = section.getConfigurationSection("drop");
        drop = dropSection != null ? Drop.createDrop(FurnitureFactory.getInstance().toolTypes, dropSection, getItemID()) : new Drop(new ArrayList<>(), false, false, getItemID());

        // NEW: Parse inline growth stages (alternative to separate items for each stage)
        List<?> stagesList = section.getList("stages");
        if (stagesList != null && !stagesList.isEmpty()) {
            growthStages = new ArrayList<>();
            for (Object stageObj : stagesList) {
                if (stageObj instanceof Map<?, ?> stageMap) {
                    ConfigurationSection stageSection = new MemoryConfiguration();
                    copyMapToSection(stageMap, stageSection);
                    // Pass the item ID for proper drop fallback (avoids NPE from empty sourceID)
                    growthStages.add(new GrowthStage(stageSection, drop, getItemID()));
                }
            }
            initialStageIndex = section.getInt("initial_stage", 0);
            evolvingFurniture = null; // Don't use legacy evolution when stages are defined
            if (!growthStages.isEmpty()) ((FurnitureFactory) getFactory()).registerEvolution();
        } else {
            growthStages = null;
            initialStageIndex = 0;
            // Legacy: single evolution section
            ConfigurationSection evoSection = section.getConfigurationSection("evolution");
            evolvingFurniture = evoSection != null ? new EvolvingFurniture(getItemID(), evoSection) : null;
            if (evolvingFurniture != null) {
                ((FurnitureFactory) getFactory()).registerEvolution();
                // Deprecation warning for legacy pattern
                if (evolvingFurniture.getNextStage() != null) {
                    Logs.logWarning("Furniture '<blue>" + getItemID() + "</blue>' uses legacy 'next_stage' evolution.");
                    Logs.logWarning("Consider migrating to inline 'stages' for better performance (no entity recreation).");
                    Logs.logWarning("See https://docs.oraxen.com/mechanics/furniture/evolution#inline-stages.", true);
                }
            }
        }

        ConfigurationSection limitedPlacingSection = section.getConfigurationSection("limited_placing");
        limitedPlacing = limitedPlacingSection != null ? new LimitedPlacing(limitedPlacingSection) : null;

        ConfigurationSection storageSection = section.getConfigurationSection("storage");
        storage = storageSection != null ? new StorageMechanic(storageSection) : null;

        ConfigurationSection blockSoundsSection = section.getConfigurationSection("block_sounds");
        blockSounds = blockSoundsSection != null ? new BlockSounds(blockSoundsSection) : null;

        ConfigurationSection jukeboxSection = section.getConfigurationSection("jukebox");
        jukebox = jukeboxSection != null ? new JukeboxBlock(mechanicFactory, jukeboxSection) : null;

        events = new BlockEvents(section, getItemID(), "furniture.events");
        // Keep event variants separate so events alone never replace the default item or its skin.
        for (String model : events.appearanceModels()) {
            ConfigurationSection config = new MemoryConfiguration();
            config.set("model", model);
            config.set("generate_model", false);
            String variant = getItemID() + "/events/" + UUID.nameUUIDFromBytes(model.getBytes(StandardCharsets.UTF_8));
            eventAppearances.put(model, new FurnitureAppearance(variant, config,
                    armorStandProperties.hasScale() ? armorStandProperties.getScale() : null));
        }
        breakable = section.getBoolean("breakable", !events.hasLeftClickEvent());

        if (section.getBoolean("rotatable", false)) {
            if (barriers.stream().anyMatch(b -> b.getX() != 0 || b.getZ() != 0)) {
                Logs.logWarning("Furniture <gold>" + getItemID() + " </gold>has barriers with non-zero X or Z coordinates.");
                Logs.logWarning("Furniture rotation will be disabled for this furniture.");
                isRotatable = false;
            } else isRotatable = true;
        } else isRotatable = false;

        ConfigurationSection blockLockerSection = section.getConfigurationSection("blocklocker");
        blockLocker = blockLockerSection != null ? new BlockLockerMechanic(blockLockerSection) : null;

        textDefinitions = parseTextDefinitions(section);
        placementModels = parsePlacementModels(section);
    }

    private Map<PlacementSurface, NamespacedKey> parsePlacementModels(ConfigurationSection section) {
        ConfigurationSection placements = section.getConfigurationSection("placements");
        if (placements == null) return Map.of();
        if (!VersionUtil.atOrAbove("1.21.2")) {
            Logs.logWarning("Ignoring placements for the furniture item <blue>" + getItemID() + "</blue> because item_model requires Minecraft 1.21.2 or newer.");
            return Map.of();
        }

        Map<PlacementSurface, NamespacedKey> models = new EnumMap<>(PlacementSurface.class);
        for (String key : placements.getKeys(false)) {
            PlacementSurface surface = PlacementSurface.fromConfig(key);
            if (surface == null) {
                Logs.logWarning("The placement <blue>" + key + "</blue> for the furniture item <blue>" + getItemID() + "</blue> was ignored. Use floor, wall, or roof.");
                continue;
            }
            ConfigurationSection placement = placements.getConfigurationSection(key);
            String itemModel = placement != null ? placement.getString("item_model") : null;
            NamespacedKey modelKey = itemModel != null ? NamespacedKey.fromString(itemModel) : null;
            if (modelKey == null) {
                Logs.logWarning("The placement <blue>" + key + "</blue> for the furniture item <blue>" + getItemID() + "</blue> was ignored because the item model <blue>" + itemModel + "</blue> is invalid.");
                continue;
            }
            models.put(surface, modelKey);
        }
        return models;
    }

    public boolean hasPlacementModels() {
        return !placementModels.isEmpty();
    }

    /** Returns the configured item model for the surface the furniture was placed on, if any. */
    public @Nullable NamespacedKey getPlacementModel(Entity baseEntity) {
        if (placementModels.isEmpty()) return null;
        String surface = baseEntity.getPersistentDataContainer().get(PLACEMENT_KEY, PersistentDataType.STRING);
        PlacementSurface placementSurface = surface != null ? PlacementSurface.fromConfig(surface) : null;
        return placementSurface != null ? placementModels.get(placementSurface) : null;
    }

    private PlacementSurface placementSurface(Location location, @Nullable BlockFace facing) {
        if (facing == BlockFace.DOWN) return PlacementSurface.ROOF;
        if (facing == null || facing.getModY() != 0) return PlacementSurface.FLOOR;
        boolean floorOnly = hasLimitedPlacing() && limitedPlacing.isFloor() && !limitedPlacing.isWall();
        return floorOnly && allowWallForLimitedFloor(location, facing) ? PlacementSurface.FLOOR : PlacementSurface.WALL;
    }

    private static ItemStack withItemModel(ItemStack item, @Nullable NamespacedKey model) {
        if (model == null) return item;
        ItemStack result = item.clone();
        ItemUtils.editItemMeta(result, meta -> meta.setItemModel(model));
        return result;
    }

    private List<BlockLocation> parseBarriers(ConfigurationSection section) {
        List<BlockLocation> parsedBarriers = new ArrayList<>();
        for (Object barrierObject : section.getList("barriers", List.of())) {
            if (barrierObject instanceof String string) {
                String[] coordinates = string.trim().split("\\s*,\\s*", -1);
                if (coordinates.length == 3) {
                    try {
                        parsedBarriers.add(new BlockLocation(Integer.parseInt(coordinates[0]),
                                Integer.parseInt(coordinates[1]), Integer.parseInt(coordinates[2])));
                        continue;
                    } catch (NumberFormatException ignored) {
                    }
                }
            }
            Logs.logError("The barrier entry <blue>" + barrierObject + "</blue> for the furniture item <blue>" + getItemID() + "</blue> is invalid. Expected '<x>,<y>,<z>' with integer coordinates.");
        }
        return List.copyOf(parsedBarriers);
    }

    private List<FurnitureHitbox> parseHitboxes(ConfigurationSection section) {
        List<FurnitureHitbox> parsedHitboxes = new ArrayList<>();
        boolean hasHitboxesSection = section.isList("hitboxes");
        if (hasHitboxesSection) {
            for (Object hitboxObject : section.getList("hitboxes", new ArrayList<>())) {
                FurnitureHitbox parsedHitbox = parseHitbox(hitboxObject);
                if (parsedHitbox != null) parsedHitboxes.add(parsedHitbox);
            }
            return List.copyOf(parsedHitboxes);
        }

        return !hasBarriers() ? List.of(new FurnitureHitbox(1.0f, 1.0f)) : List.of();
    }

    private <T> List<T> parseOffsets(ConfigurationSection section, String key, String minVersion,
                                     String singular, String plural, Function<Object, T> parser, String expected) {
        if (!section.contains(key)) return List.of();
        if (!VersionUtil.atOrAbove(minVersion)) {
            Logs.logWarning("The <blue>" + plural + "</blue> for the furniture item <blue>" + getItemID() + "</blue> require Minecraft <blue>" + minVersion + "</blue> or newer.");
            return List.of();
        }

        List<?> entries = section.getList(key);
        if (entries == null) {
            Logs.logError("The furniture item <blue>" + getItemID() + "</blue> must define a list of <blue>" + plural + "</blue>.");
            return List.of();
        }

        List<T> parsed = new ArrayList<>();
        for (Object entry : entries) {
            T value = parser.apply(entry);
            if (value != null) parsed.add(value);
            else Logs.logError("The <blue>" + singular + "</blue> <blue>" + entry + "</blue> for the furniture item <blue>" + getItemID() + "</blue> is invalid. Expected <blue>" + expected + "</blue>.");
        }
        return List.copyOf(parsed);
    }

    private List<FurnitureLight> parseFurnitureLights(ConfigurationSection section) {
        List<FurnitureLight> parsedLights = new ArrayList<>();
        if (!section.isList("lights")) return List.of();

        for (Object lightObject : section.getList("lights", new ArrayList<>())) {
            FurnitureLight parsedLight = parseFurnitureLight(lightObject);
            if (parsedLight != null) parsedLights.add(parsedLight);
        }
        return List.copyOf(parsedLights);
    }

    private List<FurnitureSeat> parseSeats(ConfigurationSection section) {
        List<FurnitureSeat> parsedSeats = new ArrayList<>();
        if (section.isList("seats")) {
            for (Object seatObject : section.getList("seats", new ArrayList<>())) {
                FurnitureSeat parsedSeat = parseSeat(seatObject);
                if (parsedSeat != null) parsedSeats.add(parsedSeat);
            }
            return List.copyOf(parsedSeats);
        }

        return List.of();
    }

    @Nullable
    private FurnitureSeat parseSeat(Object seatObject) {
        if (!(seatObject instanceof String string)) {
            Logs.logError("The seat entry for the furniture item <blue>" + getItemID() + "</blue> is invalid. Expected '<x>,<y>,<z>' or '<x>,<y>,<z> <yaw>'.");
            return null;
        }

        String[] parts = string.trim().replaceAll("\\s*,\\s*", ",").split("\\s+");
        if (parts.length < 1 || parts.length > 2) {
            Logs.logError("The seat entry <blue>" + string + "</blue> for the furniture item <blue>" + getItemID() + "</blue> is invalid. Expected '<x>,<y>,<z>' or '<x>,<y>,<z> <yaw>'.");
            return null;
        }

        String[] offsetParts = parts[0].split(",");
        if (offsetParts.length != 3) {
            Logs.logError("The seat entry <blue>" + string + "</blue> for the furniture item <blue>" + getItemID() + "</blue> is invalid. Expected '<x>,<y>,<z>' or '<x>,<y>,<z> <yaw>'.");
            return null;
        }

        try {
            double offsetX = Double.parseDouble(offsetParts[0]);
            double offsetY = Double.parseDouble(offsetParts[1]);
            double offsetZ = Double.parseDouble(offsetParts[2]);
            Float yaw = parts.length == 2 ? Float.parseFloat(parts[1]) : null;
            return new FurnitureSeat(offsetX, offsetY, offsetZ, yaw);
        } catch (NumberFormatException exception) {
            Logs.logError("The seat entry <blue>" + string + "</blue> for the furniture item <blue>" + getItemID() + "</blue> is invalid. Seat offsets and yaw must be numbers.");
            return null;
        }
    }

    @Nullable
    private FurnitureLight parseFurnitureLight(Object lightObject) {
        if (!(lightObject instanceof String string)) {
            Logs.logError("The light entry for the furniture item <blue>" + getItemID() + "</blue> is invalid. Expected '<x>,<y>,<z> <level>'.");
            return null;
        }

        // Collapse whitespace around commas first so the outer space-split still produces 2 parts.
        String[] parts = string.trim().replaceAll("\\s*,\\s*", ",").split("\\s+");
        if (parts.length != 2) {
            Logs.logError("The light entry <blue>" + string + "</blue> for the furniture item <blue>" + getItemID() + "</blue> is invalid. Expected '<x>,<y>,<z> <level>'.");
            return null;
        }

        String[] offsetParts = parts[0].split(",");
        if (offsetParts.length != 3) {
            Logs.logError("The light entry <blue>" + string + "</blue> for the furniture item <blue>" + getItemID() + "</blue> is invalid. Expected '<x>,<y>,<z> <level>'.");
            return null;
        }

        try {
            int offsetX = Integer.parseInt(offsetParts[0]);
            int offsetY = Integer.parseInt(offsetParts[1]);
            int offsetZ = Integer.parseInt(offsetParts[2]);
            int lightLevel = Math.min(15, Math.max(0, Integer.parseInt(parts[1])));
            return new FurnitureLight(new BlockLocation(offsetX, offsetY, offsetZ), lightLevel);
        } catch (NumberFormatException exception) {
            Logs.logError("The light entry <blue>" + string + "</blue> for the furniture item <blue>" + getItemID() + "</blue> is invalid. Light offsets and level must be integers.");
            return null;
        }
    }

    @Nullable
    private FurnitureHitbox parseHitbox(Object hitboxObject) {
        if (!(hitboxObject instanceof String string)) {
            Logs.logError("The hitbox entry for the furniture item <blue>" + getItemID() + "</blue> is invalid. Expected '<x>,<y>,<z> <width>,<height>'.");
            return null;
        }

        // Collapse whitespace around commas first so the outer space-split still produces 2 parts.
        String[] parts = string.trim().replaceAll("\\s*,\\s*", ",").split("\\s+");
        if (parts.length != 2) {
            Logs.logError("The hitbox entry <blue>" + string + "</blue> for the furniture item <blue>" + getItemID() + "</blue> is invalid. Expected '<x>,<y>,<z> <width>,<height>'.");
            return null;
        }

        String[] offsetParts = parts[0].split(",");
        String[] sizeParts = parts[1].split(",");
        if (offsetParts.length != 3 || sizeParts.length != 2) {
            Logs.logError("The hitbox entry <blue>" + string + "</blue> for the furniture item <blue>" + getItemID() + "</blue> is invalid. Expected '<x>,<y>,<z> <width>,<height>'.");
            return null;
        }

        try {
            double offsetX = Double.parseDouble(offsetParts[0]);
            double offsetY = Double.parseDouble(offsetParts[1]);
            double offsetZ = Double.parseDouble(offsetParts[2]);
            float width = Float.parseFloat(sizeParts[0]);
            float height = Float.parseFloat(sizeParts[1]);
            if (width <= 0 || height <= 0) {
                Logs.logError("The hitbox entry <blue>" + string + "</blue> for the furniture item <blue>" + getItemID() + "</blue> is invalid. Width and height must be positive.");
                return null;
            }
            return new FurnitureHitbox(offsetX, offsetY, offsetZ, width, height);
        } catch (NumberFormatException exception) {
            Logs.logError("The hitbox entry <blue>" + string + "</blue> for the furniture item <blue>" + getItemID() + "</blue> is invalid. Hitbox values must be numbers.");
            return null;
        }
    }

    private static List<FurnitureTextDefinition> parseTextDefinitions(ConfigurationSection section) {
        List<FurnitureTextDefinition> defs = new ArrayList<>();
        ConfigurationSection single = section.getConfigurationSection("text_entity");
        if (single != null) defs.add(FurnitureTextDefinition.parse(single));

        List<?> list = section.getList("text_entities");
        if (list != null) {
            for (int i = 0; i < list.size(); i++) {
                Object raw = list.get(i);
                if (raw instanceof Map<?, ?> map) {
                    ConfigurationSection temp = new MemoryConfiguration()
                            .createSection(section.getCurrentPath() + ".text_entities[" + i + "]");
                    copyMapToSection(map, temp);
                    defs.add(FurnitureTextDefinition.parse(temp));
                }
            }
        }
        return defs.isEmpty() ? List.of() : List.copyOf(defs);
    }

    private static void copyMapToSection(Map<?, ?> map, ConfigurationSection section) {
        for (Map.Entry<?, ?> entry : map.entrySet()) {
            String key = entry.getKey().toString();
            Object value = entry.getValue();
            if (value instanceof Map<?, ?> nested) {
                copyMapToSection(nested, section.createSection(key));
            } else {
                section.set(key, value);
            }
        }
        OraxenYaml.invalidateKeyCache(section);
    }

    public boolean hasTextDefinitions() {
        return !textDefinitions.isEmpty();
    }

    public List<FurnitureTextDefinition> getTextDefinitions() {
        return textDefinitions;
    }

    public boolean isModelEngine() {
        return modelEngineID != null;
    }

    public String getModelEngineID() {
        return modelEngineID;
    }

    public static ArmorStand getSeat(Location location) {
        Location seatLoc = BlockHelpers.toCenterBlockLocation(location);
        if (location.getWorld() == null) return null;
        for (Entity entity : location.getWorld().getNearbyEntities(seatLoc, 0.1, 4, 0.1)) {
            if (entity instanceof ArmorStand seat
                    && entity.getLocation().getX() == seatLoc.getX()
                    && entity.getLocation().getZ() == seatLoc.getZ()
                    && entity.getPersistentDataContainer().has(FURNITURE_KEY, DataType.STRING)) {
                return seat;
            }
        }

        return null;
    }

    public static ArmorStand getSeat(Entity baseEntity) {
        PersistentDataContainer pdc = baseEntity.getPersistentDataContainer();
        for (UUID seatUUID : getSeatUuids(pdc)) {
            Entity seat = Bukkit.getEntity(seatUUID);
            if (seat instanceof ArmorStand armorStand) return armorStand;
        }
        return null;
    }

    private static List<UUID> getSeatUuids(PersistentDataContainer pdc) {
        List<UUID> seatUuids = new ArrayList<>(pdc.getOrDefault(SEATS_KEY, DataType.asList(DataType.UUID), List.of()));
        UUID legacySeatUuid = pdc.get(SEAT_KEY, DataType.UUID);
        if (legacySeatUuid != null && !seatUuids.contains(legacySeatUuid)) seatUuids.add(legacySeatUuid);

        String oldUUID = pdc.has(SEAT_KEY, PersistentDataType.STRING) ? pdc.get(SEAT_KEY, PersistentDataType.STRING) : null;
        if (oldUUID != null) {
            try {
                UUID convertedUuid = UUID.fromString(oldUUID);
                if (!seatUuids.contains(convertedUuid)) seatUuids.add(convertedUuid);
                pdc.remove(SEAT_KEY);
                pdc.set(SEAT_KEY, DataType.UUID, convertedUuid);
            } catch (IllegalArgumentException ignored) {
                pdc.remove(SEAT_KEY);
            }
        }

        if (!seatUuids.isEmpty() && !pdc.has(SEATS_KEY, DataType.asList(DataType.UUID)))
            pdc.set(SEATS_KEY, DataType.asList(DataType.UUID), seatUuids);
        return seatUuids;
    }

    public boolean hasHardness() {
        return hardness != -1;
    }

    public boolean isBreakable() {
        return breakable;
    }

    public int getHardness() {
        return hardness;
    }

    public boolean hasLimitedPlacing() {
        return limitedPlacing != null;
    }

    public LimitedPlacing getLimitedPlacing() {
        return limitedPlacing;
    }

    public boolean isStorage() {
        return storage != null;
    }

    public StorageMechanic getStorage() {
        return storage;
    }

    public boolean hasBlockSounds() {
        return blockSounds != null;
    }

    public BlockSounds getBlockSounds() {
        return blockSounds;
    }

    public boolean isJukebox() {
        return jukebox != null;
    }

    public JukeboxBlock getJukebox() {
        return jukebox;
    }

    public boolean hasBarriers() {
        return !barriers.isEmpty();
    }

    /**
     * Checks if the given entity has barriers.
     * This method also checks the actual entity in-case the config changed.
     * @param baseEntity the entity to check
     * @return true if the entity has barriers
     */
    public boolean hasBarriers(@NotNull Entity baseEntity) {
        return hasBarriers() || !baseEntity.getPersistentDataContainer().getOrDefault(BARRIER_KEY, DataType.asList(BlockLocation.dataType), new ArrayList<>()).isEmpty();
    }

    public List<BlockLocation> getBarriers() {
        return barriers;
    }

    /**
     * Gets the barriers for the given entity.
     * This method also checks the actual entity in-case the config changed.
     * @param baseEntity the entity to get the barriers for
     * @return the barriers for the given entity
     */
    public List<BlockLocation> getBarriers(@NotNull Entity baseEntity) {
        List<BlockLocation> barriers = baseEntity.getPersistentDataContainer().getOrDefault(BARRIER_KEY, DataType.asList(BlockLocation.dataType), new ArrayList<>());
        return barriers.isEmpty() ? this.barriers : barriers;
    }

    public boolean hasHitbox() {
        return hitbox != null;
    }

    public FurnitureHitbox getHitbox() {
        return hitbox;
    }

    public List<FurnitureHitbox> getHitboxes() {
        return hitboxes;
    }

    boolean hasGhastHitboxes() {
        return !ghasts.isEmpty();
    }

    public static boolean isGhastHitbox(Entity entity) {
        return VersionUtil.atOrAbove("1.21.6") && FurnitureGhastEntities.isHitbox(entity);
    }

    boolean hasShulkerHitboxes() {
        return !shulkers.isEmpty();
    }

    public static boolean isShulkerHitbox(Entity entity) {
        return VersionUtil.atOrAbove("1.21.2") && FurnitureShulkerEntities.isHitbox(entity);
    }

    /**
     * Whether the entity is a solid ghast or shulker hitbox of a furniture.
     */
    public static boolean isSolidHitbox(Entity entity) {
        return isGhastHitbox(entity) || isShulkerHitbox(entity);
    }

    public boolean hasBeds() {
        return !beds.isEmpty();
    }

    List<FurnitureBed> getBeds() {
        return beds;
    }

    public boolean hasSeat() {
        return hasSeat;
    }

    public List<FurnitureSeat> getSeats() {
        return seats;
    }

    public float getSeatHeight() {
        return seatHeight;
    }

    public Drop getDrop() {
        return drop;
    }

    /**
     * Returns whether this furniture has any evolution capability (legacy or staged).
     */
    public boolean hasEvolution() {
        return evolvingFurniture != null || hasGrowthStages();
    }

    /**
     * Returns the legacy evolution config (single next_stage style).
     * Returns null if using the new staged evolution system.
     */
    public EvolvingFurniture getEvolution() {
        return evolvingFurniture;
    }

    /**
     * Returns whether this furniture uses the new inline growth stages system.
     */
    public boolean hasGrowthStages() {
        return growthStages != null && !growthStages.isEmpty();
    }

    /**
     * Returns the list of growth stages for staged evolution.
     * Returns null if using legacy evolution or no evolution.
     */
    public List<GrowthStage> getGrowthStages() {
        return growthStages;
    }

    /**
     * Returns a specific growth stage by index.
     * @param index The stage index
     * @return The GrowthStage, or null if index is out of bounds
     */
    public GrowthStage getGrowthStage(int index) {
        if (growthStages == null || index < 0 || index >= growthStages.size()) {
            return null;
        }
        return growthStages.get(index);
    }

    /**
     * Returns the initial stage index when this furniture is first placed.
     */
    public int getInitialStageIndex() {
        return initialStageIndex;
    }

    /**
     * Returns the total number of growth stages.
     */
    public int getStageCount() {
        return growthStages != null ? growthStages.size() : 0;
    }

    /**
     * Returns whether the given stage index is the final stage (no more evolution).
     */
    public boolean isFinalStage(int stageIndex) {
        if (growthStages == null) return true;
        if (stageIndex < 0 || stageIndex >= growthStages.size() - 1) return true;
        return !growthStages.get(stageIndex).hasEvolution();
    }

    public boolean isRotatable() {
        return isRotatable;
    }

    public boolean isInteractable() {
        return isRotatable || hasSeat || isStorage() || hasBeds();
    }

    public Entity place(Location location) {

        return place(location, OraxenItems.getItemById(getItemID()).build(), 0f, null, true);
    }

    public Entity place(Location location, Float yaw, BlockFace facing) {
        return place(location, OraxenItems.getItemById(getItemID()).build(), yaw, facing, true);
    }

    public Entity place(Location location, ItemStack originalItem, Float yaw, BlockFace facing, boolean checkSpace) {
        if (!location.isWorldLoaded()) return null;
        if (checkSpace && this.notEnoughSpace(yaw, location)) return null;
        assert location.getWorld() != null;
        BlockFace resolvedFacing = facing != null ? facing : BlockFace.NORTH;

        Class<? extends Entity> entityClass = getFurnitureEntityClass();
        if (entityClass == null) entityClass = ItemFrame.class;

        ItemStack item = OraxenItems.getOptionalItemById(placedItemId).map(b -> b.build().clone()).orElse(originalItem.clone());
        PlacementSurface surface = placementSurface(location, facing);
        if (evolvingFurniture == null) {
            ItemUtils.editItemMeta(item, meta -> ItemUtils.setDisplayName(meta, Component.empty()));
        }
        item.setAmount(1);

        ItemStack baseItem = item;
        boolean registerText = hasTextDefinitions();
        Entity baseEntity = EntityUtils.spawnEntity(correctedSpawnLocation(location, resolvedFacing, yaw), entityClass, (e) -> {
            if (hasPlacementModels())
                e.getPersistentDataContainer().set(PLACEMENT_KEY, PersistentDataType.STRING, surface.name().toLowerCase(Locale.ROOT));
            setEntityData(e, yaw, applyAppearance(e, baseItem), resolvedFacing);
            if (registerText) FurnitureTextRegistry.register(e, textDefinitions);
        });
        if (this.isModelEngine() && PluginUtils.isEnabled("ModelEngine")) {
            spawnModelEngineFurniture(baseEntity);
        }

        return baseEntity;
    }

    public void initializeAppearance(Map<String, ItemBuilder> items) {
        ItemBuilder item = items.getOrDefault(placedItemId, items.get(getItemID()));
        if (item == null) return;
        if (appearance != null) appearance.getRenderItems(item.getType());
        eventAppearances.values().forEach(model -> model.getRenderItems(item.getType()));
    }

    public Map<String, ItemBuilder> getAppearanceRenderItems(Material material) {
        if (appearance == null && eventAppearances.isEmpty()) return Map.of();
        Material displayMaterial = OraxenItems.getOptionalItemById(placedItemId)
                .map(ItemBuilder::getType).orElse(material);
        Map<String, ItemBuilder> renders = new LinkedHashMap<>();
        if (appearance != null) renders.putAll(appearance.getRenderItems(displayMaterial));
        eventAppearances.values().forEach(model -> renders.putAll(model.getRenderItems(displayMaterial)));
        return renders;
    }

    public ItemStack applyAppearance(ItemStack item, @Nullable String stage) {
        ItemStack result = item.clone();
        if (appearance == null) return result;
        return applyVariant(result, appearance, stage);
    }

    private ItemStack applyVariant(ItemStack result, FurnitureAppearance variant, @Nullable String stage) {
        // Render with the configured material so API callers cannot select a variant
        // for which the resource pack has no predicates.
        OraxenItems.getOptionalItemById(placedItemId).or(() -> OraxenItems.getOptionalItemById(getItemID()))
                .ifPresent(builder -> result.setType(builder.getType()));
        return variant.apply(result, stage);
    }

    /**
     * Resolves the displayed model of a placed furniture: the active jukebox or growth stage model first,
     * then the model for its placement surface, then the default model.
     */
    public ItemStack applyAppearance(Entity entity, ItemStack item) {
        boolean jukeboxModel = hasJukeboxActiveModel();
        if (jukeboxModel && MusicDiscHelpers.hasMusicDisc(entity.getPersistentDataContainer())) {
            String activeModel = jukebox.getActiveModel();
            return appearance != null && appearance.hasStage(activeModel) ? applyAppearance(item, activeModel)
                    : withItemModel(item, new NamespacedKey("oraxen", getItemID() + "/" + activeModel));
        }
        int stageIndex = entity.getPersistentDataContainer().getOrDefault(STAGE_INDEX_KEY, PersistentDataType.INTEGER, initialStageIndex);
        GrowthStage stage = hasGrowthStages() ? getGrowthStage(stageIndex) : null;
        String modelKey = stage != null ? stage.getModelKey() : null;
        if (appearance == null && modelKey != null && !modelKey.isEmpty() && VersionUtil.atOrAbove("1.21.2")) {
            ItemStack result = item.clone();
            ItemUtils.editItemMeta(result, meta -> meta.setItemModel(new NamespacedKey("oraxen",
                    getItemID() + "/" + modelKey)));
            return result;
        }
        if (modelKey != null && !modelKey.isEmpty()) return applyAppearance(item, modelKey);
        NamespacedKey model = getPlacementModel(entity);
        ItemStack result = applyAppearance(item, null);
        if (model != null) return withItemModel(result, model);
        // Replace a previous jukebox or placement model with the regular one.
        if (appearance == null && (jukeboxModel || entity.getPersistentDataContainer().has(PLACEMENT_KEY)))
            ItemUtils.editItemMeta(result, meta -> meta.setItemModel(getDefaultItemModel()));
        return result;
    }

    /** The item model of the item placed as this furniture, without any placement model. */
    public @Nullable NamespacedKey getDefaultItemModel() {
        ItemMeta meta = OraxenItems.getOptionalItemById(placedItemId).or(() -> OraxenItems.getOptionalItemById(getItemID()))
                .map(builder -> builder.build().getItemMeta()).orElse(null);
        return meta != null && meta.hasItemModel() ? meta.getItemModel() : null;
    }

    /** Keeps the placement surface of furniture that replaced another one and refreshes its model. */
    public void restorePlacement(@Nullable String surface, @Nullable Entity baseEntity) {
        if (surface == null || baseEntity == null || !hasPlacementModels()) return;
        baseEntity.getPersistentDataContainer().set(PLACEMENT_KEY, PersistentDataType.STRING, surface);
        ItemStack item = getFurnitureItem(baseEntity);
        if (item != null) setFurnitureItem(baseEntity, applyAppearance(baseEntity, item));
    }

    /** Whether this jukebox swaps to an additional item model while it plays. */
    public boolean hasJukeboxActiveModel() {
        if (jukebox == null || !jukebox.hasActiveModel()) return false;
        if (appearance != null && appearance.hasStage(jukebox.getActiveModel())) return true;
        if (!VersionUtil.atOrAbove("1.21.2") || !AppearanceMode.isItemPropertiesEnabled()) return false;
        OraxenMeta meta = OraxenItems.getOptionalItemById(getItemID()).map(ItemBuilder::getOraxenMeta).orElse(null);
        return meta != null && meta.hasAdditionalModels() && meta.getAdditionalModel(jukebox.getActiveModel()) != null;
    }

    private boolean allowWallForLimitedFloor(Location location, BlockFace blockFace) {
        if (blockFace == null) return false;
        return blockFace.getModY() == 0 && location.getBlock().getRelative(BlockFace.DOWN).isSolid();
    }

    private Location correctedSpawnLocation(Location baseLocation, BlockFace facing, float yaw) {
        if (furnitureType == FurnitureType.ARMOR_STAND) {
            Location centered = BlockHelpers.toCenterBlockLocation(baseLocation);
            if (armorStandProperties.hasTranslation()) {
                Vector rotated = rotateGroundOffset(armorStandProperties.getTranslation().clone(), yaw);
                centered.add(rotated);
            }
            return centered;
        }

        boolean isWall = hasLimitedPlacing() && limitedPlacing.isWall();
        boolean isRoof = hasLimitedPlacing() && limitedPlacing.isRoof();
        boolean isFixed = hasDisplayEntityProperties() && displayEntityProperties.getDisplayTransform() == ItemDisplay.ItemDisplayTransform.FIXED;
        Location correctedLocation = isFixed && (facing == BlockFace.UP || allowWallForLimitedFloor(baseLocation, facing))
                ? BlockHelpers.toCenterBlockLocation(baseLocation) : baseLocation.toCenterLocation();

        if (furnitureType != FurnitureType.DISPLAY_ENTITY || !hasDisplayEntityProperties()) return correctedLocation;
        if (displayEntityProperties.getDisplayTransform() != ItemDisplay.ItemDisplayTransform.NONE && !isWall && !isRoof) return correctedLocation;
        float scale = displayEntityProperties.hasScale() ? displayEntityProperties.getScale().y() : 1;
        // Since roof-furniture need to be more or less flipped, we have to add 0.5 (0.49 or it is "inside" the block above) to the Y coordinate
        if (isFixed && isWall && facing.getModY() == 0) correctedLocation.add(-facing.getModX() * (0.49 * scale), 0, -facing.getModZ() * (0.49 * scale));

        float hitboxOffset = (hasHitbox() ? getTallestHitboxHeight(hitboxes) : 1) - 1;
        double yCorrection = ((isRoof && facing == BlockFace.DOWN) ? isFixed ? 0.49 : -1 * hitboxOffset : 0);

        return correctedLocation.add(0, yCorrection, 0);
    }
    
    static Vector rotateGroundOffset(Vector offset, float yaw) {
        // Standard 2D rotation: rotate the X/Z offset by the negated yaw angle.
        double radians = Math.toRadians(-(double) yaw);
        double x = offset.getX();
        double z = offset.getZ();
        double outX = Math.cos(radians) * x - Math.sin(radians) * z;
        double outZ = Math.sin(radians) * x + Math.cos(radians) * z;
        return new Vector(outX, offset.getY(), outZ);
    }
    

    public void setEntityData(Entity entity, float yaw, BlockFace facing) {
        setEntityData(entity, yaw, getFurnitureItem(entity), facing);
    }

    public void setEntityData(Entity entity, float yaw, ItemStack item, BlockFace facing) {
        setBaseFurnitureData(entity);
        Location location = entity.getLocation();
        if (entity instanceof ItemFrame frame) {
            setFrameData(frame, item, yaw, facing);

            if (hasBarriers()) setBarrierHitbox(entity, location, yaw);
            else {
                List<Interaction> interactions = spawnInteractionEntities(frame, location, yaw, hitboxes);
                Entity interaction = interactions.isEmpty() ? null : interactions.get(0);

                Block block = location.getBlock();
                if (hasSeat() && interaction != null) {
                    List<UUID> seatUuids = spawnSeats(location, FurnitureMechanic.getFurnitureYaw(frame));
                    setSeats(frame.getPersistentDataContainer(), seatUuids);
                    for (Interaction hitbox : interactions)
                        setSeats(hitbox.getPersistentDataContainer(), seatUuids);
                }
                createInitialLight(block, entity, location, yaw);
            }
        } else if (entity instanceof ItemDisplay itemDisplay) {
            setItemDisplayData(itemDisplay, item, yaw, displayEntityProperties, facing);
            FurnitureHitbox displayHitbox = hasHitbox() ? hitbox : new FurnitureHitbox(displayEntityProperties.getDisplayWidth(), displayEntityProperties.getDisplayHeight());
            List<FurnitureHitbox> displayHitboxes = hasHitbox() ? hitboxes : List.of(displayHitbox);
            float height = getTallestHitboxHeight(displayHitboxes);
            boolean isFixed = displayEntityProperties.getDisplayTransform() == ItemDisplay.ItemDisplayTransform.FIXED;
            Location interactionLoc = location.clone().subtract(0, (hasLimitedPlacing() && limitedPlacing.isRoof() && isFixed) ? 1.5 * (height - 1) : 0, 0);
            List<Interaction> interactions = spawnInteractionEntities(itemDisplay, interactionLoc, yaw, displayHitboxes);
            Interaction interaction = interactions.isEmpty() ? null : interactions.get(0);
            Location barrierLoc = EntityUtils.isNone(itemDisplay) && displayEntityProperties.hasScale()
                            ? location.clone().subtract(0, 0.5 * displayEntityProperties.getScale().y(), 0) : location;

            if (hasBarriers()) setBarrierHitbox(entity, barrierLoc, yaw);
            else {
                if (hasSeat() && interaction != null) {
                    List<UUID> seatUuids = spawnSeats(location, yaw);
                    setSeats(itemDisplay.getPersistentDataContainer(), seatUuids);
                    for (Interaction hitbox : interactions)
                        setSeats(hitbox.getPersistentDataContainer(), seatUuids);
                }
                createInitialLight(location.getBlock(), entity, location, yaw);
            }
        } else if (entity instanceof ArmorStand armorStand) {
            setArmorStandData(armorStand, item, yaw);

            if (hasBarriers()) setBarrierHitbox(entity, location, yaw);
            else {
                List<Interaction> interactions = spawnInteractionEntities(armorStand, location, yaw, hitboxes);
                Entity interaction = interactions.isEmpty() ? null : interactions.get(0);

                Block block = location.getBlock();
                if (hasSeat()) {
                    List<UUID> seatUuids = spawnSeats(location, yaw);
                    setSeats(armorStand.getPersistentDataContainer(), seatUuids);
                    for (Interaction hitbox : interactions)
                        setSeats(hitbox.getPersistentDataContainer(), seatUuids);
                }
                createInitialLight(block, entity, location, yaw);
            }
        }
        
        if (!ghasts.isEmpty()) FurnitureGhastEntities.spawn(entity, location, yaw, getItemID(), ghasts);
        if (!shulkers.isEmpty()) FurnitureShulkerEntities.spawn(entity, location, yaw, getItemID(), shulkers);

        // Apply initial stage model for staged furniture
        // The base item shows the "seed" texture, but we need to swap to stage0's model
        if (hasGrowthStages()) {
            GrowthStage initialStage = getGrowthStage(initialStageIndex);
            if (initialStage != null && initialStage.getModelKey() != null && !initialStage.getModelKey().isEmpty()) {
                setFurnitureItemModel(entity, getItemID(), initialStage.getModelKey());
            }
        }
    }

    private List<Interaction> spawnInteractionEntities(Entity entity, Location location, float yaw, List<FurnitureHitbox> hitboxes) {
        if (hitboxes.isEmpty()) return List.of();

        PersistentDataContainer pdc = entity.getPersistentDataContainer();
        List<UUID> existingInteractionUuids = pdc.getOrDefault(INTERACTIONS_KEY, DataType.asList(DataType.UUID), List.of());
        if (!existingInteractionUuids.isEmpty() || pdc.has(INTERACTION_KEY, DataType.UUID)) {
            List<Interaction> existingInteractions = getInteractionEntities(entity);
            if (!existingInteractions.isEmpty()) return existingInteractions;

            pdc.remove(INTERACTION_KEY);
            pdc.remove(INTERACTIONS_KEY);
        }

        List<Interaction> interactions = new ArrayList<>();
        List<UUID> interactionUuids = new ArrayList<>();
        for (FurnitureHitbox hitbox : hitboxes) {
            Interaction interaction = spawnInteractionEntity(entity, location, yaw, hitbox);
            if (interaction == null) continue;
            interactions.add(interaction);
            interactionUuids.add(interaction.getUniqueId());
        }
        if (interactionUuids.isEmpty()) return interactions;
        pdc.set(INTERACTION_KEY, DataType.UUID, interactionUuids.get(0));
        pdc.set(INTERACTIONS_KEY, DataType.asList(DataType.UUID), interactionUuids);
        return interactions;
    }

    private static float getTallestHitboxHeight(List<FurnitureHitbox> hitboxes) {
        float height = 0;
        for (FurnitureHitbox hitbox : hitboxes) height = Math.max(height, hitbox.height);
        return height;
    }

    private Interaction spawnInteractionEntity(Entity entity, Location location, float yaw, FurnitureHitbox hitbox) {
        Vector offset = rotateGroundOffset(hitbox.offset(), yaw);
        Location hitboxLocation = BlockHelpers.toCenterBlockLocation(location).add(offset);

        Interaction interaction = EntityUtils.spawnEntity(hitboxLocation, Interaction.class, (i) -> {
            i.setInteractionWidth(hitbox.width);
            i.setInteractionHeight(hitbox.height);
            i.setPersistent(true);
        });
        if (interaction == null) return null;

        PersistentDataContainer pdc = interaction.getPersistentDataContainer();
        pdc.set(FURNITURE_KEY, DataType.STRING, getItemID());
        pdc.set(BASE_ENTITY_KEY, DataType.UUID, entity.getUniqueId());
        pdc.set(HITBOX_OFFSET_KEY, PersistentDataType.STRING, hitbox.offsetX + "," + hitbox.offsetY + "," + hitbox.offsetZ);

        return interaction;
    }

    private void setBaseFurnitureData(Entity entity) {
        entity.setPersistent(true);
        entity.setCustomNameVisible(false);
        PersistentDataContainer pdc = entity.getPersistentDataContainer();
        pdc.set(FURNITURE_KEY, PersistentDataType.STRING, getItemID());
        pdc.set(BARRIER_KEY, DataType.asList(BlockLocation.dataType), barriers);
        if (hasEvolution()) pdc.set(EVOLUTION_KEY, PersistentDataType.INTEGER, 0);
        // NEW: Set initial stage index for staged evolution
        if (hasGrowthStages()) pdc.set(STAGE_INDEX_KEY, PersistentDataType.INTEGER, initialStageIndex);
        if (isStorage() && getStorage().getStorageType() == StorageMechanic.StorageType.STORAGE) {
            pdc.set(StorageMechanic.STORAGE_KEY, DataType.ITEM_STACK_ARRAY, new ItemStack[]{});
        }
    }

    private void setItemDisplayData(ItemDisplay itemDisplay, ItemStack item, Float yaw, DisplayEntityProperties properties, BlockFace facing) {
        properties.ensureSameDisplayProperties(itemDisplay, getDisplayModelRotation());
        itemDisplay.setDisplayWidth(properties.getDisplayWidth());
        itemDisplay.setDisplayHeight(properties.getDisplayHeight());
        itemDisplay.setItemStack(item);

        boolean isFixed = properties.getDisplayTransform() == ItemDisplay.ItemDisplayTransform.FIXED;
        // since FIXED is meant to mimic ItemFrames, we rotate it to match the ItemFrame's rotation
        // 1.20 Fixes this, will break for 1.19.4 but added disclaimer in console
        float pitch;
        if (hasLimitedPlacing() && isFixed) {
            if (limitedPlacing.isFloor() && (facing == BlockFace.UP || allowWallForLimitedFloor(itemDisplay.getLocation(), facing))) pitch = -90;
            else if (limitedPlacing.isRoof() && facing == BlockFace.DOWN) pitch = 90;
            else pitch = 0;

            if (limitedPlacing.isRoof() && facing == BlockFace.DOWN) yaw -= 180;
            else if (limitedPlacing.isWall() && facing.getModY() == 0) yaw = 90f * facing.ordinal() - 180;
        } else pitch = 0;

        itemDisplay.setRotation(yaw, pitch);
    }

    private void setFrameData(ItemFrame frame, ItemStack item, float yaw, BlockFace facing) {
        frame.setVisible(false);
        frame.setItemDropChance(0);
        frame.setFacingDirection(facing, true);
        frame.setItem(item, false);
        frame.setRotation(yawToRotation(yaw));

        if (hasLimitedPlacing()) {
            if (limitedPlacing.isFloor() && !limitedPlacing.isWall() && frame.getLocation().getBlock().getRelative(BlockFace.DOWN).getType().isSolid())
                frame.setFacingDirection(BlockFace.UP, true);
            else if (limitedPlacing.isWall() && facing.getModY() == 0)
                frame.setRotation(Rotation.NONE);
            else if (limitedPlacing.isRoof() && facing == BlockFace.DOWN)
                frame.setFacingDirection(BlockFace.DOWN, true);
        }
    }

    private void setArmorStandData(ArmorStand armorStand, ItemStack item, float yaw) {
        armorStand.setVisible(false);
        armorStand.setBasePlate(false);
        armorStand.setArms(false);
        armorStand.setSmall(small);
        armorStand.setInvulnerable(true);
        armorStand.setGravity(false);
        armorStand.setSilent(true);
        armorStand.setCanPickupItems(false);
        armorStand.setCollidable(false);
        armorStand.setRotation(yaw, 0);
        applyArmorStandModelRotation(armorStand);
        armorStand.addEquipmentLock(EquipmentSlot.HEAD, ArmorStand.LockType.ADDING_OR_CHANGING);
        armorStand.addEquipmentLock(EquipmentSlot.HAND, ArmorStand.LockType.ADDING_OR_CHANGING);
        armorStand.addEquipmentLock(EquipmentSlot.OFF_HAND, ArmorStand.LockType.ADDING_OR_CHANGING);
        armorStand.addEquipmentLock(EquipmentSlot.CHEST, ArmorStand.LockType.ADDING_OR_CHANGING);
        armorStand.addEquipmentLock(EquipmentSlot.LEGS, ArmorStand.LockType.ADDING_OR_CHANGING);
        armorStand.addEquipmentLock(EquipmentSlot.FEET, ArmorStand.LockType.ADDING_OR_CHANGING);
        var equipment = armorStand.getEquipment();
        if (equipment != null) equipment.setHelmet(item);
    }

    public Quaternionf getDisplayModelRotation() {
        Quaternionf rotation = new Quaternionf();
        if (modelRotation != null)
            rotation.rotateXYZ((float) modelRotation.getX(), (float) modelRotation.getY(), (float) modelRotation.getZ());
        return rotation;
    }

    public void syncModelRotation(Entity entity) {
        if (entity instanceof ItemDisplay itemDisplay && furnitureType == FurnitureType.DISPLAY_ENTITY) {
            Transformation transform = itemDisplay.getTransformation();
            transform.getLeftRotation().set(getDisplayModelRotation());
            itemDisplay.setTransformation(transform);
        } else if (entity instanceof ArmorStand armorStand && furnitureType == FurnitureType.ARMOR_STAND) {
            applyArmorStandModelRotation(armorStand);
        }
    }

    private void applyArmorStandModelRotation(ArmorStand armorStand) {
        PersistentDataContainer pdc = armorStand.getPersistentDataContainer();
        if (modelRotation != null) {
            armorStand.setHeadPose(modelRotation);
            pdc.set(MODEL_ROTATION_KEY, PersistentDataType.BYTE, (byte) 1);
        } else if (pdc.has(MODEL_ROTATION_KEY, PersistentDataType.BYTE)) {
            // Only clear poses that were set by the furniture rotation option.
            armorStand.setHeadPose(EulerAngle.ZERO);
            pdc.remove(MODEL_ROTATION_KEY);
        }
    }

    private void setBarrierHitbox(Entity entity, Location location, float yaw) {
        List<Location> barrierLocations = getLocations(yaw, BlockHelpers.toCenterBlockLocation(location), barriers);
        List<UUID> seatUuids = hasSeat ? spawnSeats(location, yaw) : List.of();
        if (hasSeat) setSeats(entity.getPersistentDataContainer(), seatUuids);
        for (Location barrierLocation : barrierLocations) {
            Block block = barrierLocation.getBlock();
            block.setType(Material.BARRIER);
            PersistentDataContainer data = BlockHelpers.getPDC(block);
            data.set(FURNITURE_KEY, PersistentDataType.STRING, getItemID());
            if (hasSeat) setSeats(data, seatUuids);
            data.set(ROOT_KEY, PersistentDataType.STRING, new BlockLocation(location.clone()).toString());
            data.set(ORIENTATION_KEY, PersistentDataType.FLOAT, yaw);
            data.set(BASE_ENTITY_KEY, DataType.UUID, entity.getUniqueId());
        }
        
        // For toggle light mechanics with barriers, use updateAllBarrierBlocks to handle all barriers collectively
        // This prevents lights from adjacent barriers from being incorrectly removed
        ToggleLightMechanic toggleLight = getToggleLightMechanic();
        if (hasFurnitureLights()) {
            createFurnitureLights(BlockHelpers.toCenterBlockLocation(entity.getLocation()), yaw);
        } else if (toggleLight != null && (toggleLight.hasToggleLight() || toggleLight.getBaseLightLevel() > 0)) {
            toggleLight.updateAllBarrierBlocks(this, entity);
        } else {
            // Fallback to per-barrier light creation for regular light mechanics
            // This is safe because LightMechanic.createBlockLight doesn't remove lights first
            for (Location barrierLocation : barrierLocations) {
                createInitialLight(barrierLocation.getBlock(), entity, location, yaw);
            }
            // Also create light at base entity location for regular light mechanics
            createInitialLight(entity.getLocation().getBlock(), entity, location, yaw);
        }
    }

    void spawnModelEngineFurniture(Entity entity) {
        ModeledEntity modelEntity = ModelEngineAPI.getOrCreateModeledEntity(entity);
        ActiveModel activeModel = ModelEngineAPI.createActiveModel(getModelEngineID());
        ModelEngineUtils.addModel(modelEntity, activeModel, true);
        ModelEngineUtils.setRotationLock(modelEntity, false);
        modelEntity.setBaseEntityVisible(false);
    }

    public static ItemStack getFurnitureItem(Entity entity) {
        return switch (entity.getType()) {
            case ARMOR_STAND -> {
                var equipment = ((ArmorStand) entity).getEquipment();
                yield equipment != null ? equipment.getHelmet() : null;
            }
            case ITEM_DISPLAY -> ((ItemDisplay) entity).getItemStack();
            default -> ((ItemFrame) entity).getItem();
        };
    }

    public static ItemStack getDropItem(Entity entity, String itemId, ItemStack inventoryItem) {
        ItemStack placed = getFurnitureItem(entity);
        if (!itemId.equals(OraxenItems.getIdByItem(placed)) || placed.getType() != inventoryItem.getType())
            return inventoryItem;

        ItemMeta original = inventoryItem.getItemMeta();
        if (original == null) return placed;
        FurnitureMechanic mechanic = OraxenFurniture.getFurnitureMechanic(itemId);
        ItemUtils.editItemMeta(placed, meta -> {
            ItemUtils.setDisplayName(meta, ItemUtils.getDisplayName(original));
            if (mechanic == null) return;
            if (mechanic.appearance != null || mechanic.eventAppearances.values().stream()
                    .anyMatch(model -> model.matches(placed.getType(), meta))) {
                FurnitureAppearance.copyModel(original, meta);
            } else if (VersionUtil.atOrAbove("1.21.2") && meta.hasItemModel()
                    && mechanic.isFurnitureModel(entity, meta.getItemModel())) {
                meta.setItemModel(original.hasItemModel() ? original.getItemModel() : null);
            }
        });
        return placed;
    }

    private boolean isFurnitureModel(Entity entity, NamespacedKey model) {
        if (model.equals(getPlacementModel(entity))) return true;
        String prefix = getItemID() + "/";
        if (!model.getNamespace().equals("oraxen") || !model.getKey().startsWith(prefix)) return false;
        String key = model.getKey().substring(prefix.length());
        if (hasJukeboxActiveModel() && key.equals(jukebox.getActiveModel())) return true;
        return hasGrowthStages() && growthStages.stream().anyMatch(stage -> key.equals(stage.getModelKey()));
    }

    public static void setFurnitureItem(Entity entity, ItemStack item) {
        switch (entity.getType()) {
            case ITEM_FRAME, GLOW_ITEM_FRAME -> ((ItemFrame) entity).setItem(item, false);
            case ARMOR_STAND -> {
                var equipment = ((ArmorStand) entity).getEquipment();
                if (equipment != null) equipment.setHelmet(item);
            }
            case ITEM_DISPLAY -> ((ItemDisplay) entity).setItemStack(item);
            default -> {
            }
        }
    }

    // Track which legacy fallback warnings have been logged to avoid spam
    private static final Set<String> loggedLegacyWarnings = ConcurrentHashMap.newKeySet();
    // Base entities that Oraxen removes itself after clearing their barriers and sub-entities
    private static final Set<UUID> removingBaseEntities = ConcurrentHashMap.newKeySet();

    /**
     * Swaps the item model of a furniture entity to a different model key.
     * Uses the item_model component (1.21.2+) or falls back to legacy item lookup.
     * 
     * @param entity The furniture base entity
     * @param itemId The base item ID (e.g., "weed_seed")
     * @param modelKey The model key from Pack.models (e.g., "stage2"), or null to reset to base model
     */
    public static void setFurnitureItemModel(Entity entity, String itemId, @Nullable String modelKey) {
        ItemStack furnitureItem = getFurnitureItem(entity);
        if (furnitureItem == null || !furnitureItem.hasItemMeta()) return;
        
        FurnitureMechanic mechanic = OraxenFurniture.getFurnitureMechanic(itemId);
        if (mechanic != null && mechanic.appearance != null) {
            if (modelKey == null || mechanic.appearance.hasStage(modelKey)) {
                setFurnitureItem(entity, mechanic.applyAppearance(furnitureItem, modelKey));
                return;
            }
            // Older servers can still use separate stage items when the appearance has no stage model.
            if (VersionUtil.atOrAbove("1.21.2")) return;
        }

        if (VersionUtil.atOrAbove("1.21.2")) {
            // Use item_model component for efficient model swap
            ItemMeta itemMeta = furnitureItem.getItemMeta();
            NamespacedKey modelNsKey = modelKey != null 
                    ? new NamespacedKey("oraxen", itemId + "/" + modelKey)
                    : new NamespacedKey("oraxen", itemId);
            itemMeta.setItemModel(modelNsKey);
            furnitureItem.setItemMeta(itemMeta);
            setFurnitureItem(entity, furnitureItem);
        } else {
            // Fallback for older versions: try to find a legacy item with naming convention
            // Pattern: itemId_modelKey (e.g., "weed_seed_stage0")
            if (modelKey == null) {
                // Reset to base item
                ItemStack baseItem = OraxenItems.getOptionalItemById(itemId)
                        .map(b -> b.build().clone())
                        .orElse(null);
                if (baseItem != null) {
                    ItemUtils.editItemMeta(baseItem, meta -> ItemUtils.setDisplayName(meta, Component.empty()));
                    setFurnitureItem(entity, baseItem);
                }
                return;
            }
            
            // Try legacy naming patterns: itemId_modelKey, itemId + modelKey
            String[] legacyPatterns = {
                itemId + "_" + modelKey,           // weed_seed_stage0
                itemId + modelKey,                 // weed_seedstage0 (unlikely but check)
                itemId.replace("_seed", "_plant_" + modelKey), // weed_plant_stage0 (common pattern)
                itemId.replace("_seeds", "_" + modelKey)       // grape_stage0 (if seeds → stages)
            };
            
            for (String legacyId : legacyPatterns) {
                ItemStack legacyItem = OraxenItems.getOptionalItemById(legacyId)
                        .map(b -> b.build().clone())
                        .orElse(null);
                if (legacyItem != null) {
                    ItemUtils.editItemMeta(legacyItem, meta -> ItemUtils.setDisplayName(meta, Component.empty()));
                    setFurnitureItem(entity, legacyItem);
                    return;
                }
            }
            
            // No legacy item found - log warning once per unique combo
            String warningKey = itemId + "/" + modelKey;
            if (!loggedLegacyWarnings.contains(warningKey)) {
                loggedLegacyWarnings.add(warningKey);
                Logs.logWarning("Inline stages for '<blue>" + itemId + "</blue>' require MC 1.21.2+ for model swapping.");
                Logs.logWarning("On older versions, create legacy items (e.g., '<blue>" + itemId + "</blue>_<blue>" + modelKey + "</blue>') or upgrade.", true);
            }
        }
    }

    public void removeSolid(Entity baseEntity, Location rootLocation, float orientation) {
        // Placement turns FIXED displays on a roof by 180 degrees and tilts them to pitch 90,
        // but keeps the original yaw for their barriers. Later updates keep that rotation.
        if (baseEntity instanceof ItemDisplay && baseEntity.getLocation().getPitch() == 90f)
            orientation = orientation - 180;
        List<BlockLocation> blockLocations = baseEntity.getPersistentDataContainer().getOrDefault(BARRIER_KEY, DataType.asList(BlockLocation.dataType), new ArrayList<>());
        List<BlockLocation> barriersToRemove = blockLocations.isEmpty() ? getBarriers() : blockLocations;
        Location barrierRootLocation = BlockHelpers.toCenterBlockLocation(rootLocation);
        List<Location> barrierLocations = getLocations(orientation, barrierRootLocation, barriersToRemove);
        removeFurnitureLights(barrierRootLocation, orientation);

        Set<Long> alreadyRemoved = new HashSet<>();
        for (Location location : barrierLocations) {
            Block block = location.getBlock();
            if (hasSeat) removeFurnitureSeat(location);
            if (removeBarrierBlock(block, baseEntity))
                alreadyRemoved.add(packBlockKey(block.getX(), block.getY(), block.getZ()));
        }
        removeNearbyMarkedBarriers(baseEntity, barrierRootLocation, barrierLocations, alreadyRemoved);
        removeBaseEntity(baseEntity);
    }

    /**
     * Fallback recovery for orphaned barriers tied to the same base entity.
     * Scans only the AABB enclosing the *rotated* world-space barrier
     * positions (not a cube around the root) and skips blocks whose chunks
     * are unloaded so we never force chunk loading from a removal path.
     * Coordinates already cleaned by the primary loop are skipped via
     * {@code alreadyRemoved}.
     * <p>
     * Note: callers must pass the rotated {@code barrierLocations} list (as
     * produced by {@link #getLocations}). Passing raw unrotated
     * {@link BlockLocation} offsets would leave orphans on rotated
     * non-symmetric furniture.
     */
    private void removeNearbyMarkedBarriers(Entity baseEntity, Location rootLocation,
                                            List<Location> barrierLocations,
                                            Set<Long> alreadyRemoved) {
        if (barrierLocations.isEmpty()) return;
        World world = rootLocation.getWorld();
        if (world == null) return;

        int minX = Integer.MAX_VALUE, minY = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE;
        int maxX = Integer.MIN_VALUE, maxY = Integer.MIN_VALUE, maxZ = Integer.MIN_VALUE;
        for (Location loc : barrierLocations) {
            int bx = loc.getBlockX();
            int by = loc.getBlockY();
            int bz = loc.getBlockZ();
            minX = Math.min(minX, bx);
            minY = Math.min(minY, by);
            minZ = Math.min(minZ, bz);
            maxX = Math.max(maxX, bx);
            maxY = Math.max(maxY, by);
            maxZ = Math.max(maxZ, bz);
        }
        // Pad by 1 to catch off-by-one rotations
        minX -= 1;
        minY -= 1;
        minZ -= 1;
        maxX += 1;
        maxY += 1;
        maxZ += 1;

        for (int x = minX; x <= maxX; x++) {
            for (int z = minZ; z <= maxZ; z++) {
                if (!world.isChunkLoaded(x >> 4, z >> 4)) continue;
                for (int y = minY; y <= maxY; y++) {
                    if (!alreadyRemoved.add(packBlockKey(x, y, z))) continue;
                    Block block = world.getBlockAt(x, y, z);
                    // Only remove seats after barrier ownership has been verified by
                    // removeBarrierBlock (returns true). Otherwise, a barrier in the
                    // padded AABB belonging to a neighboring furniture would have its
                    // seat deleted as collateral damage.
                    Location barrierLoc = block.getLocation();
                    if (removeBarrierBlock(block, baseEntity) && hasSeat) {
                        removeFurnitureSeat(BlockHelpers.toCenterBlockLocation(barrierLoc));
                    }
                }
            }
        }
    }

    private static long packBlockKey(int x, int y, int z) {
        return ((long) (x & 0x3FFFFFF) << 38) | ((long) (z & 0x3FFFFFF) << 12) | (y & 0xFFF);
    }

    private boolean removeBarrierBlock(Block block, Entity baseEntity) {
        if (block.getType() != Material.BARRIER) return false;
        PersistentDataContainer pdc = BlockHelpers.getPDC(block);
        UUID owner = pdc.get(BASE_ENTITY_KEY, DataType.UUID);
        if (owner == null || !owner.equals(baseEntity.getUniqueId())) return false;

        removeFurnitureSeats(pdc);
        block.setType(Material.AIR);
        BlockHelpers.removePDC(block);
        removeLight(block);
        return true;
    }

    public void removeNonSolidFurniture(Entity baseEntity) {
        removeBaseEntity(baseEntity);
    }

    static boolean isRemovingBaseEntity(Entity baseEntity) {
        return removingBaseEntities.contains(baseEntity.getUniqueId());
    }

    private void removeBaseEntity(Entity baseEntity) {
        if (baseEntity == null) return;
        UUID baseUuid = baseEntity.getUniqueId();
        int baseEntityId = baseEntity.getEntityId();
        removeSubEntitiesOfFurniture(baseEntity);
        if (!baseEntity.isDead()) {
            removingBaseEntities.add(baseUuid);
            try {
                baseEntity.remove();
            } finally {
                removingBaseEntities.remove(baseUuid);
            }
        }
        SchedulerUtil.runTask(() -> {
            FurnitureTextEntry entry = FurnitureTextRegistry.byUuid(baseUuid);
            if (entry != null && entry.getBaseEntityId() == baseEntityId)
                FurnitureTextPacketBridge.destroyAndUnregister(baseUuid);
            else
                FurnitureTextRegistry.unregister(baseUuid, baseEntityId);
        });
    }

    private void removeSubEntitiesOfFurniture(Entity baseEntity) {
        removeInitialLight(baseEntity);
        if (VersionUtil.atOrAbove("1.21.6")) FurnitureGhastEntities.remove(baseEntity);
        if (VersionUtil.atOrAbove("1.21.2")) {
            FurnitureShulkerEntities.remove(baseEntity);
            FurnitureBeds.leave(baseEntity);
        }
        if (hasSeat) {
            removeFurnitureSeats(baseEntity.getPersistentDataContainer());
            removeFurnitureSeat(baseEntity.getLocation());
        }

        for (Interaction interaction : getInteractionEntities(baseEntity))
            SchedulerUtil.runOnOwningThread(interaction, () -> {
                if (!interaction.isDead()) interaction.remove();
            });
    }

    private void removeFurnitureSeat(Location location) {
        ArmorStand seat = getSeat(location);
        if (seat != null) {
            removeSeatOnOwningThread(seat);
        }
    }

    private static void removeFurnitureSeats(PersistentDataContainer pdc) {
        for (UUID seatUuid : getSeatUuids(pdc)) {
            Entity seatEntity = Bukkit.getEntity(seatUuid);
            if (seatEntity instanceof ArmorStand seat) {
                removeSeatOnOwningThread(seat);
            }
        }
    }

    private static void removeSeatOnOwningThread(ArmorStand seat) {
        SchedulerUtil.runOnOwningThread(seat, () -> {
            seat.getPassengers().forEach(seat::removePassenger);
            if (!seat.isDead()) seat.remove();
        });
    }

    public List<Location> getLocations(float rotation, Location center, List<BlockLocation> relativeCoordinates) {
        List<Location> output = new ArrayList<>();
        for (BlockLocation modifier : relativeCoordinates)
            output.add(modifier.groundRotate(rotation).add(center));
        return output;
    }

    public boolean notEnoughSpace(float yaw, Location rootLocation) {
        if (!hasBarriers()) return false;
        return !getLocations(yaw, rootLocation, getBarriers()).stream().map(l -> l.getBlock().getType())
                .allMatch(BlockHelpers::isReplaceable);
    }

    public static float getFurnitureYaw(Entity entity) {
        FurnitureMechanic mechanic = OraxenFurniture.getFurnitureMechanic(entity);
        if (mechanic == null) return entity.getLocation().getYaw();

        if (entity instanceof ItemFrame itemFrame) {
            if (mechanic.hasLimitedPlacing() && mechanic.limitedPlacing.isWall() && itemFrame.getFacing().getModY() == 0)
                return entity.getLocation().getYaw();
            else return rotationToYaw(itemFrame.getRotation());
        } else return entity.getLocation().getYaw();
    }

    public static float rotationToYaw(Rotation rotation) {
        return (Arrays.asList(Rotation.values()).indexOf(rotation) * 360f) / 8f;
    }

    public static Rotation yawToRotation(float yaw) {
        return Rotation.values()[Math.round(yaw / 45f) & 0x7];
    }

    private void showModel(Entity baseEntity, List<String> models) {
        SchedulerUtil.runOnOwningThread(baseEntity, () -> {
            if (!baseEntity.isValid()) return;
            ItemStack current = getFurnitureItem(baseEntity);
            if (current == null || current.getType().isAir()) return;
            int next = models.size() == 1 ? 0 : nextModelIndex(current, models);
            FurnitureAppearance target = eventAppearances.get(models.get(next));
            setFurnitureItem(baseEntity, applyVariant(current.clone(), target, null));
        });
    }

    private int nextModelIndex(ItemStack current, List<String> models) {
        ItemMeta meta = current.getItemMeta();
        if (meta == null) return 0;
        for (int i = 0; i < models.size(); i++) {
            if (eventAppearances.get(models.get(i)).matches(current.getType(), meta))
                return (i + 1) % models.size();
        }

        // Placement and event variants have different IDs even when they display the same model.
        String displayed;
        if (appearance != null) {
            displayed = appearance.displayedModel(current.getType(), meta);
        } else {
            displayed = OraxenItems.getOptionalItemById(placedItemId).or(() -> OraxenItems.getOptionalItemById(getItemID()))
                    .filter(item -> FurnitureAppearance.matches(item, meta))
                    .map(ItemBuilder::getOraxenMeta).map(OraxenMeta::getModelName).orElse(null);
        }
        return displayed == null ? 0 : (models.indexOf(displayed) + 1) % models.size();
    }

    void runPlaceEvents(Player player, Entity baseEntity) {
        events.runPlace(player, models -> showModel(baseEntity, models));
    }

    boolean runEvents(Player player, Action action, @Nullable Entity baseEntity) {
        return events.run(player, action, baseEntity == null ? null : models -> showModel(baseEntity, models));
    }

    public void runBreakEvents(Player player) {
        events.runBreak(player);
    }

    public void runPlaceEvents(Player player) {
        events.runPlace(player);
    }

    public void runSitEvents(Player player) {
        events.runSit(player);
    }

    public boolean runEvents(Player player, Action action) {
        return events.run(player, action);
    }

    private List<UUID> spawnSeats(Location rootLocation, float yaw) {
        List<UUID> seatUuids = new ArrayList<>();
        for (FurnitureSeat seat : seats) {
            UUID seatUuid = spawnSeat(rootLocation, seat, yaw);
            if (seatUuid != null) seatUuids.add(seatUuid);
        }
        return List.copyOf(seatUuids);
    }

    @Nullable
    private UUID spawnSeat(Location rootLocation, FurnitureSeat furnitureSeat, float yaw) {
        Vector rotatedOffset = furnitureSeat.rotatedOffset(yaw);
        float rotationYaw = furnitureSeat.rotatedYaw(yaw);
        Location seatLocation = BlockHelpers.toCenterBlockLocation(rootLocation).add(rotatedOffset);
        seatLocation.setYaw(rotationYaw);
        seatLocation.setPitch(0);
        final ArmorStand seat = EntityUtils.spawnEntity(seatLocation, ArmorStand.class, (ArmorStand stand) -> {
            stand.setVisible(false);
            stand.setRotation(rotationYaw, 0);
            stand.setInvulnerable(true);
            stand.setPersistent(true);
            // Do NOT use setMarker(true): marker stands have a zero-height bounding box, which
            // changes the passenger mount offset and makes players sit visibly lower than on the
            // non-marker stands persisted by earlier versions (mixed seat heights per world).
            stand.setAI(false);
            stand.setCollidable(false);
            stand.setGravity(false);
            stand.setSilent(true);
            stand.setCustomNameVisible(false);
            stand.setCanPickupItems(false);
            stand.addEquipmentLock(EquipmentSlot.HEAD, ArmorStand.LockType.ADDING_OR_CHANGING);
            stand.addEquipmentLock(EquipmentSlot.HAND, ArmorStand.LockType.ADDING_OR_CHANGING);
            stand.addEquipmentLock(EquipmentSlot.OFF_HAND, ArmorStand.LockType.ADDING_OR_CHANGING);
            stand.addEquipmentLock(EquipmentSlot.CHEST, ArmorStand.LockType.ADDING_OR_CHANGING);
            stand.addEquipmentLock(EquipmentSlot.LEGS, ArmorStand.LockType.ADDING_OR_CHANGING);
            stand.addEquipmentLock(EquipmentSlot.FEET, ArmorStand.LockType.ADDING_OR_CHANGING);
            stand.getPersistentDataContainer().set(FURNITURE_KEY, PersistentDataType.STRING, getItemID());
        });
        return seat != null ? seat.getUniqueId() : null;
    }

    private static void setSeats(PersistentDataContainer pdc, List<UUID> seatUuids) {
        if (seatUuids.isEmpty()) return;
        pdc.set(SEAT_KEY, DataType.UUID, seatUuids.get(0));
        pdc.set(SEATS_KEY, DataType.asList(DataType.UUID), seatUuids);
    }

    @Nullable
    public Entity getBaseEntity(Block block) {
        PersistentDataContainer pdc = BlockHelpers.getPDC(block);
        if (pdc.isEmpty()) return null;
        String serializedRoot = pdc.get(ROOT_KEY, PersistentDataType.STRING);
        if (serializedRoot == null) return null;
        final BlockLocation blockLoc = new BlockLocation(serializedRoot);
        Location originLoc = blockLoc.toLocation(block.getWorld());

        if (pdc.has(BASE_ENTITY_KEY, DataType.UUID))
            return Bukkit.getEntity(pdc.getOrDefault(BASE_ENTITY_KEY, DataType.UUID, UUID.randomUUID()));
        else if (hasBarriers()) for (Entity entity : block.getWorld().getNearbyEntities(originLoc, 1, 1, 1)) {
            if (entity.getType() == getFurnitureEntityType()
                    && entity.getLocation().getBlockX() == originLoc.getBlockX()
                    && entity.getLocation().getBlockY() == originLoc.getBlockY()
                    && entity.getLocation().getBlockZ() == originLoc.getBlockZ()
                    && OraxenFurniture.isFurniture(block))
                return getBaseEntity(entity);
        }

        return null;
    }

    @Nullable
    public Entity getBaseEntity(Entity entity) {
        // If the entity is the same type as the base entity, return it
        // Since ItemDisplay entities have no hitbox it will only be for ITEM_FRAME based ones
        if (getFurnitureEntityType() == entity.getType()) return entity;
        UUID baseEntityUUID = entity.getPersistentDataContainer().get(BASE_ENTITY_KEY, DataType.UUID);
        if (isSolidHitbox(entity)) return baseEntityUUID == null ? null : Bukkit.getEntity(baseEntityUUID);
        // If the baseEntity is null but the entity is a furniture, assume the config has changed the baseEntity type
        // This would cause the above check to fail and assume it is the interaction entity or not a furniture
        if (baseEntityUUID == null && OraxenFurniture.isFurniture(entity) && !OraxenFurniture.isInteractionEntity(entity))
            return entity;
        return baseEntityUUID != null && Bukkit.getEntity(baseEntityUUID) != null ? Bukkit.getEntity(baseEntityUUID) : getBaseEntityAlter(entity);
    }

    /**
     * Old method and inefficient method for getting the interaction entity. Kept for backwards compatibility.
     * When ran it will update the furniture to the new method without needing to replace it
     *
     * @apiNote Remove for 1.20
     */
    @Nullable
    private Entity getBaseEntityAlter(Entity entity) {
        // If the entity is the same type as the base entity, return it
        // Since ItemDisplay entities have no hitbox it will only be for ITEM_FRAME based ones
        if (getFurnitureEntityType() == entity.getType()) return entity;

        PersistentDataContainer pdc = entity.getPersistentDataContainer();
        Location location = pdc.get(ROOT_KEY, DataType.LOCATION);
        if (location == null || !location.isWorldLoaded()) return null;
        assert location.getWorld() != null;
        for (Entity baseEntity : location.getWorld().getNearbyEntities(location, 0.1, 0.1, 0.1)) {
            if (baseEntity.getType() != getFurnitureEntityType()) continue;
            if (!OraxenFurniture.isFurniture(baseEntity)) continue;
            // Update to new format
            entity.getPersistentDataContainer().set(BASE_ENTITY_KEY, DataType.UUID, baseEntity.getUniqueId());
            return baseEntity;
        }
        return null;
    }

    @Nullable
    public Interaction getInteractionEntity(@NotNull Entity baseEntity) {
        List<Interaction> interactions = getInteractionEntities(baseEntity);
        return interactions.isEmpty() ? null : interactions.get(0);
    }

    public List<Interaction> getInteractionEntities(@NotNull Entity baseEntity) {
        PersistentDataContainer pdc = baseEntity.getPersistentDataContainer();
        List<UUID> interactionUUIDs = pdc.getOrDefault(INTERACTIONS_KEY, DataType.asList(DataType.UUID), new ArrayList<>());
        UUID legacyInteractionUUID = pdc.get(INTERACTION_KEY, DataType.UUID);
        if (legacyInteractionUUID != null && !interactionUUIDs.contains(legacyInteractionUUID)) {
            List<UUID> mergedInteractionUUIDs = new ArrayList<>();
            mergedInteractionUUIDs.add(legacyInteractionUUID);
            mergedInteractionUUIDs.addAll(interactionUUIDs);
            interactionUUIDs = mergedInteractionUUIDs;
        }

        List<Interaction> interactions = new ArrayList<>();
        for (UUID interactionUUID : interactionUUIDs) {
            if (Bukkit.getEntity(interactionUUID) instanceof Interaction interaction)
                interactions.add(interaction);
        }

        if (!interactions.isEmpty()) return interactions;

        Interaction legacyInteraction = getInteractionEntityAlter(baseEntity);
        return legacyInteraction != null ? List.of(legacyInteraction) : List.of();
    }

    /**
     * Old method and inefficient method for getting the interaction entity. Kept for backwards compatibility.
     * When ran it will update the furniture to the new method without needing to replace it
     *
     * @apiNote Remove for 1.20
     */
    @Nullable
    private Interaction getInteractionEntityAlter(Entity baseEntity) {
        for (Entity entity : baseEntity.getNearbyEntities(0.1, 0.1, 0.1)) {
            if (!(entity instanceof Interaction interaction)) continue;
            PersistentDataContainer pdc = interaction.getPersistentDataContainer();
            if (pdc.has(FURNITURE_KEY, DataType.STRING) && pdc.getOrDefault(FURNITURE_KEY, DataType.STRING, "").equals(getItemID())) {
                if (pdc.has(ROOT_KEY, DataType.LOCATION) && Objects.equals(pdc.get(ROOT_KEY, DataType.LOCATION), baseEntity.getLocation())) {
                    // Update to new format
                    baseEntity.getPersistentDataContainer().set(INTERACTION_KEY, DataType.UUID, interaction.getUniqueId());
                    return interaction;
                }
            }
        }
        return null;
    }

    public FurnitureType getFurnitureType() {
        return furnitureType;
    }

    public EntityType getFurnitureEntityType() {

        return switch (furnitureType) {
            case ITEM_FRAME -> EntityType.ITEM_FRAME;
            case GLOW_ITEM_FRAME -> EntityType.GLOW_ITEM_FRAME;
            case DISPLAY_ENTITY -> EntityType.ITEM_DISPLAY;
            case ARMOR_STAND -> EntityType.ARMOR_STAND;
        };
    }

    public Class<? extends Entity> getFurnitureEntityClass() {
        return switch (furnitureType) {
            case ITEM_FRAME -> ItemFrame.class;
            case GLOW_ITEM_FRAME -> GlowItemFrame.class;
            case DISPLAY_ENTITY -> ItemDisplay.class;
            case ARMOR_STAND -> ArmorStand.class;
        };
    }

    public boolean hasDisplayEntityProperties() {
        return displayEntityProperties != null;
    }

    public DisplayEntityProperties getDisplayEntityProperties() {
        return displayEntityProperties;
    }

    public static void sitOnSeat(PersistentDataContainer pdc, Player player) {
        sitOnSeat(pdc, player, null);
    }

    static void sitOnSeat(PersistentDataContainer pdc, Player player, @Nullable Entity baseEntity) {
        Entity bestStand = null;
        double bestDistance = Double.MAX_VALUE;
        for (UUID entityUuid : getSeatUuids(pdc)) {
            Entity stand = Bukkit.getEntity(entityUuid);
            if (stand == null || !stand.getPassengers().isEmpty()) continue;

            double distance = stand.getLocation().distanceSquared(player.getLocation());
            if (distance < bestDistance) {
                bestStand = stand;
                bestDistance = distance;
            }
        }

        if (bestStand == null) return;

        // Teleport the seat entity to the correct position asynchronously before mounting
        FurniturePacketDispatcher.teleportAsync(bestStand, bestStand.getLocation());
        Entity finalBestStand = bestStand;
        String itemID = pdc.get(FURNITURE_KEY, PersistentDataType.STRING);
        FurnitureMechanic mechanic = itemID != null ? OraxenFurniture.getFurnitureMechanic(itemID) : null;
        SchedulerUtil.runForEntity(bestStand, () -> {
            if (finalBestStand.addPassenger(player) && mechanic != null)
                SchedulerUtil.runForEntity(player, () -> mechanic.events.runSit(player,
                        baseEntity == null ? null : models -> mechanic.showModel(baseEntity, models)), null);
        }, null);
    }

    public RestrictedRotation getRestrictedRotation() {
        return restrictedRotation;
    }

    public void rotateFurniture(Entity baseEntity) {
        float oldYaw = FurnitureMechanic.getFurnitureYaw(baseEntity);
        Rotation newRotation = rotateClockwise(yawToRotation(oldYaw));
        float newYaw = FurnitureMechanic.rotationToYaw(newRotation);
        if (hasFurnitureLights())
            removeFurnitureLights(BlockHelpers.toCenterBlockLocation(baseEntity.getLocation()), oldYaw);

        if (baseEntity instanceof ItemFrame frame) frame.setRotation(newRotation);
        else baseEntity.setRotation(newYaw, baseEntity.getLocation().getPitch());
        updateFurnitureHitboxes(baseEntity, newYaw);
        if (VersionUtil.atOrAbove("1.21.6")) FurnitureGhastEntities.rotate(baseEntity, newYaw);
        if (VersionUtil.atOrAbove("1.21.2")) {
            FurnitureShulkerEntities.rotate(baseEntity, newYaw);
            FurnitureBeds.leave(baseEntity);
        }
        updateFurnitureSeats(baseEntity, newYaw);
        if (hasFurnitureLights())
            createFurnitureLights(BlockHelpers.toCenterBlockLocation(baseEntity.getLocation()), newYaw);

        FurnitureTextEntry textEntry = FurnitureTextRegistry.updateBaseEntity(baseEntity);
        if (textEntry != null) FurnitureTextPacketBridge.respawnTrackedViewers(textEntry);
    }

    private void updateFurnitureHitboxes(Entity baseEntity, float yaw) {
        List<FurnitureHitbox> activeHitboxes = getActiveHitboxes(baseEntity);
        if (activeHitboxes.isEmpty()) return;

        List<Interaction> interactions = getInteractionEntities(baseEntity);
        if (interactions.isEmpty()) return;

        Location rootLocation = getInteractionRootLocation(baseEntity, activeHitboxes);
        int count = Math.min(interactions.size(), activeHitboxes.size());
        for (int i = 0; i < count; i++) {
            Interaction interaction = interactions.get(i);
            FurnitureHitbox hitbox = activeHitboxes.get(i);
            Vector rotatedOffset = rotateGroundOffset(hitbox.offset(), yaw);
            Location hitboxLocation = BlockHelpers.toCenterBlockLocation(rootLocation).add(rotatedOffset);
            FurniturePacketDispatcher.teleportAsync(interaction, hitboxLocation);
        }
    }

    private List<FurnitureHitbox> getActiveHitboxes(Entity baseEntity) {
        if (hasHitbox()) return hitboxes;
        if (baseEntity instanceof ItemDisplay && hasDisplayEntityProperties())
            return List.of(new FurnitureHitbox(displayEntityProperties.getDisplayWidth(), displayEntityProperties.getDisplayHeight()));
        return List.of();
    }

    private Location getInteractionRootLocation(Entity baseEntity, List<FurnitureHitbox> activeHitboxes) {
        Location rootLocation = baseEntity.getLocation();
        if (!(baseEntity instanceof ItemDisplay) || !hasDisplayEntityProperties()) return rootLocation;

        float height = getTallestHitboxHeight(activeHitboxes);
        boolean isFixed = displayEntityProperties.getDisplayTransform() == ItemDisplay.ItemDisplayTransform.FIXED;
        if (hasLimitedPlacing() && limitedPlacing.isRoof() && isFixed)
            return rootLocation.clone().subtract(0, 1.5 * (height - 1), 0);

        return rootLocation;
    }

    private void updateFurnitureSeats(Entity baseEntity, float yaw) {
        if (!hasSeat) return;

        List<UUID> seatUuids = getSeatUuids(baseEntity.getPersistentDataContainer());
        if (seatUuids.isEmpty()) return;

        Location rootLocation = baseEntity.getLocation();
        int count = Math.min(seatUuids.size(), seats.size());
        for (int i = 0; i < count; i++) {
            Entity seatEntity = Bukkit.getEntity(seatUuids.get(i));
            if (!(seatEntity instanceof ArmorStand seat)) continue;

            FurnitureSeat furnitureSeat = seats.get(i);
            Vector rotatedOffset = furnitureSeat.rotatedOffset(yaw);
            float rotationYaw = furnitureSeat.rotatedYaw(yaw);
            Location seatLocation = BlockHelpers.toCenterBlockLocation(rootLocation).add(rotatedOffset);
            seatLocation.setYaw(rotationYaw);
            seatLocation.setPitch(0);
            // Passengers block teleports, so eject them first and re-add them once the
            // async teleport has completed on the seat's region thread (Folia-safe)
            List<Entity> passengers = new ArrayList<>(seat.getPassengers());
            passengers.forEach(seat::removePassenger);
            FurniturePacketDispatcher.teleportAsync(seat, seatLocation, () -> {
                seat.setRotation(rotationYaw, 0);
                passengers.forEach(seat::addPassenger);
            });
        }
    }

    private Rotation rotateClockwise(Rotation rotation) {
        int offset = restrictedRotation == RestrictedRotation.VERY_STRICT ? 2 : 1;
        return Rotation.values()[(rotation.ordinal() + offset) & 0x7];
    }

    public BlockLockerMechanic getBlockLocker() {
        return blockLocker;
    }

    public boolean hasLight() {
        return light.hasLightLevel() || hasFurnitureLights();
    }

    public LightMechanic getLight() {
        return light;
    }

    public boolean hasFurnitureLights() {
        return !furnitureLights.isEmpty();
    }

    public List<FurnitureLight> getFurnitureLights() {
        return furnitureLights;
    }

    private void createInitialLight(Block block, Entity baseEntity, Location rootLocation, float yaw) {
        if (hasFurnitureLights()) {
            createFurnitureLights(BlockHelpers.toCenterBlockLocation(rootLocation), yaw);
            return;
        }

        ToggleLightMechanic toggleLight = getToggleLightMechanic();
        if (toggleLight != null) {
            int lightLevel;
            if (baseEntity != null && toggleLight.hasToggleLight()) {
                // Check toggle state from entity if available
                lightLevel = toggleLight.isToggledOn(baseEntity) ? toggleLight.getToggleLightLevel() : toggleLight.getBaseLightLevel();
            } else {
                // Use base light level for initial placement
                lightLevel = toggleLight.getBaseLightLevel();
            }
            // Only update if toggle light has functionality or light level > 0
            if (toggleLight.hasToggleLight() || lightLevel > 0) {
                toggleLight.updateLight(block, lightLevel);
                return;
            }
        }
        // Fallback to regular light mechanic if toggle-light not found or has no light
        if (light.hasLightLevel()) {
            light.createBlockLight(block);
        }
    }

    private void createFurnitureLights(Location rootLocation, float yaw) {
        for (FurnitureLight furnitureLight : furnitureLights) {
            Location lightLocation = furnitureLight.offset().groundRotate(yaw).add(rootLocation);
            LightMechanic.createBlockLight(lightLocation.getBlock(), furnitureLight.lightLevel());
        }
    }

    private List<Location> getFurnitureLightLocations(Location rootLocation, float yaw) {
        List<Location> locations = new ArrayList<>();
        for (FurnitureLight furnitureLight : furnitureLights)
            locations.add(furnitureLight.offset().groundRotate(yaw).add(rootLocation));
        return locations;
    }

    private ToggleLightMechanic getToggleLightMechanic() {
        ToggleLightMechanicFactory factory = ToggleLightMechanicFactory.getInstance();
        if (factory == null) {
            MechanicFactory mechanicFactory = MechanicsManager.getMechanicFactory("toggle_light");
            if (mechanicFactory instanceof ToggleLightMechanicFactory) {
                factory = (ToggleLightMechanicFactory) mechanicFactory;
            } else {
                return null;
            }
        }
        return factory != null ? factory.getMechanic(getItemID()) : null;
    }

    public void removeBarrierLight(Block block) {
        removeLight(block);
    }

    private void removeLight(Block block) {
        ToggleLightMechanic toggleLight = getToggleLightMechanic();
        if (toggleLight != null && (toggleLight.hasToggleLight() || toggleLight.getBaseLightLevel() > 0)) {
            toggleLight.updateLight(block, 0);
        } else if (light.hasLightLevel()) {
            light.removeBlockLight(block);
        }
    }

    private void removeInitialLight(Entity baseEntity) {
        if (hasFurnitureLights()) {
            removeFurnitureLights(BlockHelpers.toCenterBlockLocation(baseEntity.getLocation()), FurnitureMechanic.getFurnitureYaw(baseEntity));
        } else {
            removeLight(baseEntity.getLocation().getBlock());
        }
    }

    private void removeFurnitureLights(Location rootLocation, float yaw) {
        if (!hasFurnitureLights()) return;
        for (Location lightLocation : getFurnitureLightLocations(rootLocation, yaw))
            LightMechanic.removeBlockLightAt(lightLocation.getBlock());
    }

    public void refreshLight(Entity baseEntity) {
        if (baseEntity == null) return;
        
        ToggleLightMechanic toggleLight = getToggleLightMechanic();
        if (toggleLight == null || (!toggleLight.hasToggleLight() && toggleLight.getBaseLightLevel() <= 0)) {
            return;
        }

        if (hasBarriers(baseEntity)) {
            // updateAllBarrierBlocks now handles both barrier blocks and base entity location
            toggleLight.updateAllBarrierBlocks(this, baseEntity);
        } else {
            Block block = baseEntity.getLocation().getBlock();
            int lightLevel = toggleLight.hasToggleLight() && toggleLight.isToggledOn(baseEntity) 
                    ? toggleLight.getToggleLightLevel() 
                    : toggleLight.getBaseLightLevel();
            toggleLight.updateLight(block, lightLevel);
        }
    }
}
