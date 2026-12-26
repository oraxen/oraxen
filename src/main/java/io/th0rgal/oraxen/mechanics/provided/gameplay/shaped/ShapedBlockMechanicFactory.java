package io.th0rgal.oraxen.mechanics.provided.gameplay.shaped;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import io.th0rgal.oraxen.OraxenPlugin;
import io.th0rgal.oraxen.configs.Settings;
import io.th0rgal.oraxen.items.OraxenMeta;
import io.th0rgal.oraxen.mechanics.ConfigProperty;
import io.th0rgal.oraxen.mechanics.Mechanic;
import io.th0rgal.oraxen.mechanics.MechanicFactory;
import io.th0rgal.oraxen.mechanics.MechanicInfo;
import io.th0rgal.oraxen.mechanics.MechanicsManager;
import io.th0rgal.oraxen.mechanics.PropertyType;
import io.th0rgal.oraxen.mechanics.provided.gameplay.block.CustomBlockService;
import io.th0rgal.oraxen.utils.BlockHelpers;
import io.th0rgal.oraxen.utils.OraxenYaml;
import io.th0rgal.oraxen.utils.VersionUtil;
import io.th0rgal.oraxen.utils.logs.Logs;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.persistence.PersistentDataContainer;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

@MechanicInfo(
    category = "gameplay",
    description = "Allows creating custom stairs, slabs, doors, trapdoors, grates, and bulbs (transparent blocks) using waxed copper blocks as base"
)
public class ShapedBlockMechanicFactory extends MechanicFactory {

    private static final String MINIMUM_VERSION = "1.20.4";
    private static ShapedBlockMechanicFactory instance;

    // Map of Material -> Mechanic for quick lookup
    private final Map<Material, ShapedBlockMechanic> mechanicByMaterial = new ConcurrentHashMap<>();

    // Track which item owns each variation per block type
    private final Map<ShapedBlockType, Map<Integer, String>> usedVariations = new HashMap<>();

    // Store model names for blockstate generation
    private final Map<Material, String> modelByMaterial = new HashMap<>();

    // Store texture info for generating variant models (supports multiple textures for doors)
    private final Map<Material, List<String>> texturesByMaterial = new HashMap<>();

    // Store parent model overrides (from Pack.parent_model) for base block model generation
    private final Map<Material, String> parentModelByMaterial = new HashMap<>();

    // Store block type for each material
    private final Map<Material, ShapedBlockType> typeByMaterial = new HashMap<>();

    private final List<String> toolTypes;
    private final boolean convertVanillaWaxed;
    private final boolean handleWorldGeneration;
    private final boolean registerListeners;
    private boolean enabled;

    @ConfigProperty(type = PropertyType.STRING, description = "Type of shaped block: STAIR, SLAB, DOOR, TRAPDOOR, GRATE, BULB")
    public static final String PROP_TYPE = "type";

    @ConfigProperty(type = PropertyType.INTEGER, description = "Custom variation (1-4, maps to copper oxidation states)", defaultValue = "1", min = 1, max = 4)
    public static final String PROP_CUSTOM_VARIATION = "custom_variation";

    @ConfigProperty(type = PropertyType.INTEGER, description = "Block hardness for mining", defaultValue = "3", min = -1)
    public static final String PROP_HARDNESS = "hardness";

    public ShapedBlockMechanicFactory(ConfigurationSection section) {
        this(section, true);
    }

    public ShapedBlockMechanicFactory(ConfigurationSection section, boolean registerListeners) {
        super(section);
        instance = this;
        CustomBlockService.clearShapedBlocks();
        toolTypes = section.getStringList("tool_types");
        convertVanillaWaxed = section.getBoolean("convert_vanilla_waxed", true);
        handleWorldGeneration = section.getBoolean("handle_world_generation", true);
        this.registerListeners = registerListeners;
        enabled = false;

        if (!isSupportedServerVersion()) {
            if (Settings.DEBUG.toBool()) {
                Logs.logWarning("Shaped block mechanic is disabled on this server version. It requires Minecraft <blue>" + MINIMUM_VERSION + "</blue>+.");
            }
            return;
        }

        // Initialize variation tracking
        for (ShapedBlockType type : ShapedBlockType.values()) {
            usedVariations.put(type, new HashMap<>());
        }

        if (Settings.DEBUG.toBool()) {
            Logs.logSuccess("The shaped block mechanic factory was initialized with the tool types <blue>" + toolTypes + "</blue>.");
        }
    }

    public static ShapedBlockMechanicFactory getInstance() {
        return instance;
    }

    public static boolean isEnabled() {
        return instance != null && instance.enabled && MechanicsManager.isMechanicEnabled("block");
    }

    public static boolean isSupportedServerVersion() {
        return VersionUtil.atOrAbove(MINIMUM_VERSION);
    }

    public static void clearInstance(ShapedBlockMechanicFactory factory) {
        if (instance == factory) instance = null;
    }

    private String itemId(ConfigurationSection section) {
        ConfigurationSection itemSection = section.getParent() != null ? section.getParent().getParent() : null;
        return itemSection != null ? itemSection.getName() : section.getCurrentPath();
    }

    /**
     * Whether to convert vanilla waxed copper blocks to non-waxed variants
     * with a marker to prevent oxidation. This allows vanilla copper appearance
     * while reserving waxed materials for custom blocks.
     */
    public boolean convertVanillaWaxed() {
        return convertVanillaWaxed;
    }

    /**
     * Whether to handle waxed copper blocks in world generation (e.g., Trial Chambers).
     * Converts them to non-waxed variants with oxidation prevention.
     */
    public boolean handleWorldGeneration() {
        return handleWorldGeneration;
    }

    private void enable() {
        if (enabled) return;
        enabled = true;

        // Register pack modifier to generate blockstate files after all items are parsed
        OraxenPlugin.get().getResourcePack().addModifiers(getMechanicID(), packFolder -> generateBlockstates());

        if (registerListeners) {
            MechanicsManager.registerListeners(OraxenPlugin.get(), getMechanicID(),
                new ShapedBlockMechanicListener(this));
        }
    }

    @Override
    public Mechanic parse(ConfigurationSection section) {
        if (!isSupportedServerVersion()) {
            Logs.logWarning("Ignoring the shaped block mechanic for <blue>" + itemId(section) + "</blue> because shaped blocks require Minecraft <blue>" + MINIMUM_VERSION + "</blue>+.");
            return null;
        }

        enable();
        ShapedBlockMechanic mechanic = new ShapedBlockMechanic(this, section);

        // Validate and register the variation
        ShapedBlockType type = mechanic.getBlockType();
        int variation = mechanic.getCustomVariation();

        Map<Integer, String> variations = usedVariations.get(type);
        String previousItem = variations.get(variation);
        if (previousItem != null && !previousItem.equals(mechanic.getItemID())) {
            Logs.logError("The custom_variation <blue>" + variation + "</blue> for the <blue>" + type + "</blue> shaped block in the item <blue>" + mechanic.getItemID() + "</blue> is already used by <blue>" + previousItem + "</blue>.");
            return null;
        }
        variations.put(variation, mechanic.getItemID());

        // Register the mechanic by material
        mechanicByMaterial.put(mechanic.getPlacedMaterial(), mechanic);
        CustomBlockService.registerShapedBlock(mechanic.getPlacedMaterial(), mechanic);

        // Store model name for blockstate generation
        String modelName = mechanic.getModel(section.getParent().getParent());
        if (Settings.DEBUG.toBool()) {
            Logs.logInfo("The shaped block <blue>" + mechanic.getItemID() + "</blue> uses the model <blue>" + modelName + "</blue>.");
        }
        if (modelName != null) {
            modelByMaterial.put(mechanic.getPlacedMaterial(), modelName);
            typeByMaterial.put(mechanic.getPlacedMaterial(), type);
            if (Settings.DEBUG.toBool()) {
                Logs.logInfo("Stored model for <blue>" + mechanic.getPlacedMaterial() + "</blue> -> <blue>" + modelName + "</blue>");
            }

            // Store textures for generating variant models
            // First check for mechanic-level textures (block-specific), then fall back to Pack textures
            List<String> blockTextures = getBlockTextures(section, type);
            if (blockTextures.isEmpty()) {
                // Fall back to Pack textures
                ConfigurationSection packSection = OraxenYaml.getConfigurationSection(
                        section.getParent().getParent(), "pack");
                if (packSection != null) {
                    blockTextures = new ArrayList<>(OraxenMeta.readTextures(packSection));
                }
            }
            if (!blockTextures.isEmpty()) {
                if (Settings.DEBUG.toBool()) {
                    Logs.logInfo("The textures <blue>" + blockTextures + "</blue> were stored for <blue>" + mechanic.getPlacedMaterial() + "</blue>.");
                }
                texturesByMaterial.put(mechanic.getPlacedMaterial(), blockTextures);
            }

            String parentModel = OraxenYaml.getString(section.getParent().getParent(), "pack.parent_model");
            if (parentModel != null && !parentModel.isBlank()) {
                parentModelByMaterial.put(mechanic.getPlacedMaterial(), parentModel);
            }
        } else {
            Logs.logWarning("No model found for shaped block <blue>" + mechanic.getItemID() + "</blue>");
        }

        addToImplemented(mechanic);
        if (Settings.DEBUG.toBool()) {
            Logs.logSuccess("The shaped block item <blue>" + mechanic.getItemID() + "</blue> was registered as the <blue>" + type + "</blue> variation <blue>" + variation + "</blue> with the material <blue>" + mechanic.getPlacedMaterial() + "</blue>.");
        }
        return mechanic;
    }

    /**
     * Get block-specific textures from mechanic config.
     * Supports both list format and map format (for doors with bottom/top).
     */
    private List<String> getBlockTextures(ConfigurationSection section, ShapedBlockType type) {
        List<String> textures = new ArrayList<>();

        // Check for textures map (e.g., textures.bottom, textures.top)
        ConfigurationSection texturesSection = section.getConfigurationSection("textures");
        if (texturesSection != null) {
            if (type == ShapedBlockType.DOOR) {
                String bottom = texturesSection.getString("bottom");
                String top = texturesSection.getString("top");
                if (bottom != null) textures.add(bottom);
                if (top != null) textures.add(top);
            } else {
                // For other types, use single texture
                // Check multiple possible keys: texture, all, side
                String texture = texturesSection.getString("texture");
                if (texture == null) texture = texturesSection.getString("all");
                if (texture == null) texture = texturesSection.getString("side");
                if (texture != null) textures.add(texture);
            }
        }

        // Check for textures list
        if (textures.isEmpty()) {
            textures.addAll(OraxenMeta.readTextures(section));
        }

        return textures;
    }

    /**
     * Generate blockstate files and variant models for all registered shaped blocks
     */
    private void generateBlockstates() {
        if (Settings.DEBUG.toBool()) {
            Logs.logInfo("Generating blockstates for <blue>" + modelByMaterial.size() + "</blue> shaped blocks");
        }
        for (Map.Entry<Material, String> entry : modelByMaterial.entrySet()) {
            Material material = entry.getKey();
            String modelName = entry.getValue();
            List<String> textures = texturesByMaterial.get(material);
            ShapedBlockType type = typeByMaterial.get(material);
            String parentModelOverride = parentModelByMaterial.get(material);

            // Generate variant models if needed
            if (textures != null && !textures.isEmpty() && type != null) {
                generateVariantModels(type, modelName, textures, parentModelOverride);
            }

            String blockstateName = material.name().toLowerCase() + ".json";
            String blockstateContent = generateBlockstateForMaterial(material, modelName);

            OraxenPlugin.get().getResourcePack().writeStringToVirtual(
                "assets/minecraft/blockstates", blockstateName, blockstateContent);

            if (Settings.DEBUG.toBool()) {
                Logs.logSuccess("Generated blockstate for <blue>" + material + "</blue> -> <blue>" + modelName + "</blue>");
            }
        }
    }

    /**
     * Generate variant models for block types that need multiple models
     */
    private void generateVariantModels(ShapedBlockType type, String modelName, List<String> textures, String parentModelOverride) {
        String primaryTexture = textures.get(0);

        // Always generate the base block model in the block/ folder
        generateBaseBlockModel(type, modelName, textures, parentModelOverride);

        switch (type) {
            case STAIR -> {
                // Generate inner and outer stair models for corner shapes
                generateStairVariantModels(modelName, primaryTexture);
            }
            case SLAB -> {
                // Generate slab_top and double slab models
                generateSlabVariantModels(modelName, primaryTexture);
            }
            case DOOR -> {
                // Generate all door variant models (uses both textures)
                generateDoorVariantModels(modelName, textures);
            }
            case TRAPDOOR -> {
                // Generate trapdoor variants
                generateTrapdoorVariantModels(modelName, primaryTexture);
            }
            default -> {
                // Grates use the base model only
            }
        }
    }

    /**
     * Generate the base block model in the block/ folder for blockstate references
     */
    private void generateBaseBlockModel(ShapedBlockType type, String modelName, List<String> textureList, String parentModelOverride) {
        JsonObject model = new JsonObject();
        JsonObject textures = new JsonObject();

        String primaryTexture = normalizeTexturePath(textureList.get(0));
        String secondaryTexture = textureList.size() > 1 ? normalizeTexturePath(textureList.get(1)) : primaryTexture;

        if (Settings.DEBUG.toBool()) {
            Logs.logInfo("The base block model <blue>" + modelName + "</blue> is being generated with the textures <blue>" + primaryTexture + "</blue> and <blue>" + secondaryTexture + "</blue>.");
        }

        switch (type) {
            case STAIR -> {
                model.addProperty("parent", "block/stairs");
                textures.addProperty("bottom", primaryTexture);
                textures.addProperty("top", primaryTexture);
                textures.addProperty("side", primaryTexture);
            }
            case SLAB -> {
                model.addProperty("parent", "block/slab");
                textures.addProperty("bottom", primaryTexture);
                textures.addProperty("top", primaryTexture);
                textures.addProperty("side", primaryTexture);
            }
            case TRAPDOOR -> {
                model.addProperty("parent", "block/template_trapdoor_bottom");
                textures.addProperty("texture", primaryTexture);
            }
            case DOOR -> {
                // For doors: first texture = bottom, second texture = top
                model.addProperty("parent", "block/door_bottom_left");
                textures.addProperty("bottom", primaryTexture);
                textures.addProperty("top", secondaryTexture);
            }
            case GRATE -> {
                // For GRATE, the vanilla copper-grate block provides the cutout render layer.
                // We still want the model to behave "leaf-like" when stacking blocks.
                //
                // If the pack parent_model requests block/leaves, generate an explicit model:
                // - Outer cube matches vanilla leaves (with cullface, like real leaves)
                // - Inner inset cube renders even when adjacent blocks cull the shared face,
                //   which makes stacked blocks visually "layer" instead of disappearing.
                String parent = parentModelOverride;
                if (parent != null && parent.equals("block/leaves")) {
                    model.addProperty("parent", "block/block");

                    textures.addProperty("all", primaryTexture);
                    textures.addProperty("particle", primaryTexture);
                    model.add("textures", textures);

                    JsonArray elements = new JsonArray();

                    // Outer cube (vanilla leaves-like, includes cullface)
                    elements.add(createCubeElement(0.0, 16.0, true));
                    // Inner inset cube (no cullface to create depth/layering when stacked)
                    elements.add(createCubeElement(0.01, 15.99, false));

                    model.add("elements", elements);

                    OraxenPlugin.get().getResourcePack().writeStringToVirtual(
                        "assets/minecraft/models/block", modelName + ".json", model.toString());

                    if (Settings.DEBUG.toBool()) {
                        Logs.logInfo("Generated base block model for <blue>" + modelName + "</blue>");
                    }
                    return;
                }

                if (parent == null || parent.isBlank()) parent = "block/cube_all";
                model.addProperty("parent", parent);
                textures.addProperty("all", primaryTexture);
            }
            case BULB -> {
                // For transparent blocks like leaves, use block/leaves parent
                // which has the proper render type for transparency
                String parent = parentModelOverride;
                if (parent == null || parent.isBlank()) parent = "block/leaves";
                model.addProperty("parent", parent);
                textures.addProperty("all", primaryTexture);
            }
        }

        model.add("textures", textures);

        OraxenPlugin.get().getResourcePack().writeStringToVirtual(
            "assets/minecraft/models/block", modelName + ".json", model.toString());

        if (Settings.DEBUG.toBool()) {
            Logs.logInfo("Generated base block model for <blue>" + modelName + "</blue>");
        }
    }

    private JsonObject createCubeElement(double from, double to, boolean includeCullfaces) {
        JsonObject element = new JsonObject();

        JsonArray fromArr = new JsonArray();
        fromArr.add(from);
        fromArr.add(from);
        fromArr.add(from);

        JsonArray toArr = new JsonArray();
        toArr.add(to);
        toArr.add(to);
        toArr.add(to);

        element.add("from", fromArr);
        element.add("to", toArr);

        JsonObject faces = new JsonObject();
        faces.add("down", createFace("down", includeCullfaces));
        faces.add("up", createFace("up", includeCullfaces));
        faces.add("north", createFace("north", includeCullfaces));
        faces.add("south", createFace("south", includeCullfaces));
        faces.add("west", createFace("west", includeCullfaces));
        faces.add("east", createFace("east", includeCullfaces));
        element.add("faces", faces);

        return element;
    }

    private JsonObject createFace(String cullface, boolean includeCullfaces) {
        JsonObject face = new JsonObject();

        // Always full-face UVs since these are cube elements
        JsonArray uv = new JsonArray();
        uv.add(0);
        uv.add(0);
        uv.add(16);
        uv.add(16);
        face.add("uv", uv);

        face.addProperty("texture", "#all");
        if (includeCullfaces) face.addProperty("cullface", cullface);
        return face;
    }

    /**
     * Generate slab variant models (_top and _double)
     */
    private void generateSlabVariantModels(String modelName, String texture) {
        String texturePath = normalizeTexturePath(texture);

        // Top slab model
        JsonObject topModel = new JsonObject();
        topModel.addProperty("parent", "block/slab_top");
        JsonObject topTextures = new JsonObject();
        topTextures.addProperty("bottom", texturePath);
        topTextures.addProperty("top", texturePath);
        topTextures.addProperty("side", texturePath);
        topModel.add("textures", topTextures);

        // Write to block/ subdirectory since blockstates look there by default
        OraxenPlugin.get().getResourcePack().writeStringToVirtual(
            "assets/minecraft/models/block", modelName + "_top.json", topModel.toString());

        // Double slab model (full block)
        JsonObject doubleModel = new JsonObject();
        doubleModel.addProperty("parent", "block/cube_all");
        JsonObject doubleTextures = new JsonObject();
        doubleTextures.addProperty("all", texturePath);
        doubleModel.add("textures", doubleTextures);

        OraxenPlugin.get().getResourcePack().writeStringToVirtual(
            "assets/minecraft/models/block", modelName + "_double.json", doubleModel.toString());

        if (Settings.DEBUG.toBool()) {
            Logs.logInfo("Generated slab variant models for <blue>" + modelName + "</blue>");
        }
    }

    /**
     * Generate stair variant models (_inner and _outer for corner shapes)
     */
    private void generateStairVariantModels(String modelName, String texture) {
        String texturePath = normalizeTexturePath(texture);

        // Inner corner stair model
        JsonObject innerModel = new JsonObject();
        innerModel.addProperty("parent", "block/inner_stairs");
        JsonObject innerTextures = new JsonObject();
        innerTextures.addProperty("bottom", texturePath);
        innerTextures.addProperty("top", texturePath);
        innerTextures.addProperty("side", texturePath);
        innerModel.add("textures", innerTextures);

        OraxenPlugin.get().getResourcePack().writeStringToVirtual(
            "assets/minecraft/models/block", modelName + "_inner.json", innerModel.toString());

        // Outer corner stair model
        JsonObject outerModel = new JsonObject();
        outerModel.addProperty("parent", "block/outer_stairs");
        JsonObject outerTextures = new JsonObject();
        outerTextures.addProperty("bottom", texturePath);
        outerTextures.addProperty("top", texturePath);
        outerTextures.addProperty("side", texturePath);
        outerModel.add("textures", outerTextures);

        OraxenPlugin.get().getResourcePack().writeStringToVirtual(
            "assets/minecraft/models/block", modelName + "_outer.json", outerModel.toString());

        if (Settings.DEBUG.toBool()) {
            Logs.logInfo("Generated stair variant models for <blue>" + modelName + "</blue>");
        }
    }

    /**
     * Generate door variant models (all 8 combinations of half/hinge/open)
     */
    private void generateDoorVariantModels(String modelName, List<String> textureList) {
        // For doors: first texture = bottom, second texture = top
        String bottomTexture = normalizeTexturePath(textureList.get(0));
        String topTexture = textureList.size() > 1 ? normalizeTexturePath(textureList.get(1)) : bottomTexture;

        // Model variants: {half}_{hinge}_{open}
        String[][] doorVariants = {
            {"lower", "left", "false", "block/door_bottom_left"},
            {"lower", "left", "true", "block/door_bottom_left_open"},
            {"lower", "right", "false", "block/door_bottom_right"},
            {"lower", "right", "true", "block/door_bottom_right_open"},
            {"upper", "left", "false", "block/door_top_left"},
            {"upper", "left", "true", "block/door_top_left_open"},
            {"upper", "right", "false", "block/door_top_right"},
            {"upper", "right", "true", "block/door_top_right_open"}
        };

        for (String[] variant : doorVariants) {
            String half = variant[0];
            String hinge = variant[1];
            String open = variant[2];
            String parentModel = variant[3];

            String suffix = "_" + half;
            if (hinge.equals("right")) suffix += "_hinge";
            if (open.equals("true")) suffix += "_open";

            JsonObject model = new JsonObject();
            model.addProperty("parent", parentModel);
            JsonObject textures = new JsonObject();
            textures.addProperty("bottom", bottomTexture);
            textures.addProperty("top", topTexture);
            model.add("textures", textures);

            OraxenPlugin.get().getResourcePack().writeStringToVirtual(
                "assets/minecraft/models/block", modelName + suffix + ".json", model.toString());
        }

        if (Settings.DEBUG.toBool()) {
            Logs.logInfo("Door variant models were generated for <blue>" + modelName + "</blue> with the bottom texture <blue>" + bottomTexture + "</blue> and the top texture <blue>" + topTexture + "</blue>.");
        }
    }

    /**
     * Normalize texture path - add default/ prefix if no folder specified
     */
    private String normalizeTexturePath(String texture) {
        String path = texture.endsWith(".png") ? texture.substring(0, texture.length() - 4) : texture;
        if (!path.contains("/")) {
            return "default/" + path;
        }
        return path;
    }

    /**
     * Generate trapdoor variant models (_bottom, _open and _top)
     */
    private void generateTrapdoorVariantModels(String modelName, String texture) {
        String texturePath = normalizeTexturePath(texture);

        // Bottom trapdoor model (closed, on bottom half)
        JsonObject bottomModel = new JsonObject();
        bottomModel.addProperty("parent", "block/template_trapdoor_bottom");
        JsonObject bottomTextures = new JsonObject();
        bottomTextures.addProperty("texture", texturePath);
        bottomModel.add("textures", bottomTextures);

        // Write to block/ subdirectory since blockstates look there by default
        OraxenPlugin.get().getResourcePack().writeStringToVirtual(
            "assets/minecraft/models/block", modelName + "_bottom.json", bottomModel.toString());

        // Open trapdoor model
        JsonObject openModel = new JsonObject();
        openModel.addProperty("parent", "block/template_trapdoor_open");
        JsonObject openTextures = new JsonObject();
        openTextures.addProperty("texture", texturePath);
        openModel.add("textures", openTextures);

        OraxenPlugin.get().getResourcePack().writeStringToVirtual(
            "assets/minecraft/models/block", modelName + "_open.json", openModel.toString());

        // Top trapdoor model (closed, on top half)
        JsonObject topModel = new JsonObject();
        topModel.addProperty("parent", "block/template_trapdoor_top");
        JsonObject topTextures = new JsonObject();
        topTextures.addProperty("texture", texturePath);
        topModel.add("textures", topTextures);

        OraxenPlugin.get().getResourcePack().writeStringToVirtual(
            "assets/minecraft/models/block", modelName + "_top.json", topModel.toString());

        if (Settings.DEBUG.toBool()) {
            Logs.logInfo("Generated trapdoor variant models for <blue>" + modelName + "</blue>");
        }
    }

    /**
     * Generate blockstate JSON for a specific material type
     */
    private String generateBlockstateForMaterial(Material material, String modelName) {
        ShapedBlockType type = ShapedBlockType.fromMaterial(material);
        if (type == null) return "{}";

        // Model names need block/ prefix for blockstate references
        // Strip any leading path segments to get just the model name
        String simpleModelName = modelName;
        if (modelName.contains("/")) {
            simpleModelName = modelName.substring(modelName.lastIndexOf("/") + 1);
        }
        // Add block/ prefix for blockstate model references
        String blockModelName = "block/" + simpleModelName;

        return switch (type) {
            case STAIR -> generateStairsBlockstate(blockModelName);
            case SLAB -> generateSlabBlockstate(blockModelName);
            case DOOR -> generateDoorBlockstate(blockModelName);
            case TRAPDOOR -> generateTrapdoorBlockstate(blockModelName);
            case GRATE -> generateGrateBlockstate(blockModelName);
            case BULB -> generateBulbBlockstate(blockModelName);
        };
    }

    /**
     * Generate blockstate for stairs with all facing/half/shape combinations
     */
    private String generateStairsBlockstate(String modelName) {
        JsonObject blockstate = new JsonObject();
        JsonObject variants = new JsonObject();

        String[] facings = {"east", "north", "south", "west"};
        String[] halves = {"bottom", "top"};
        String[] shapes = {"inner_left", "inner_right", "outer_left", "outer_right", "straight"};

        // Model rotations for each facing direction
        Map<String, Integer> yRotations = Map.of(
            "east", 0, "south", 90, "west", 180, "north", 270
        );

        for (String facing : facings) {
            for (String half : halves) {
                for (String shape : shapes) {
                    String variantKey = "facing=" + facing + ",half=" + half + ",shape=" + shape + ",waterlogged=false";
                    String variantKeyWater = "facing=" + facing + ",half=" + half + ",shape=" + shape + ",waterlogged=true";

                    JsonObject model = createStairModelVariant(modelName, facing, half, shape, yRotations.get(facing));

                    variants.add(variantKey, model);
                    variants.add(variantKeyWater, model.deepCopy());
                }
            }
        }

        blockstate.add("variants", variants);
        return blockstate.toString();
    }

    private JsonObject createStairModelVariant(String baseModel, String facing, String half, String shape, int baseY) {
        JsonObject model = new JsonObject();

        // Select the appropriate model based on shape
        String modelPath = baseModel;
        if (shape.startsWith("inner_")) {
            modelPath = baseModel + "_inner";
        } else if (shape.startsWith("outer_")) {
            modelPath = baseModel + "_outer";
        }
        model.addProperty("model", modelPath);

        // Calculate rotations based on facing, half, and shape
        // This follows vanilla Minecraft's stair rotation logic:
        // - Bottom half: _left shapes rotate -90 (270), _right and straight use base rotation
        // - Top half: _right shapes rotate +90, _left and straight use base rotation
        int x = half.equals("top") ? 180 : 0;
        int y = baseY;

        if (half.equals("bottom")) {
            // Bottom half: _left shapes rotate -90 (270)
            if (shape.equals("inner_left") || shape.equals("outer_left")) {
                y = (y + 270) % 360;
            }
        } else {
            // Top half: _right shapes rotate +90
            if (shape.equals("inner_right") || shape.equals("outer_right")) {
                y = (y + 90) % 360;
            }
        }

        if (x != 0) model.addProperty("x", x);
        if (y != 0) model.addProperty("y", y);
        model.addProperty("uvlock", true);

        return model;
    }

    /**
     * Generate blockstate for slabs
     */
    private String generateSlabBlockstate(String modelName) {
        JsonObject blockstate = new JsonObject();
        JsonObject variants = new JsonObject();

        String[] types = {"bottom", "double", "top"};

        for (String type : types) {
            String variantKey = "type=" + type + ",waterlogged=false";
            String variantKeyWater = "type=" + type + ",waterlogged=true";

            JsonObject model = new JsonObject();
            if (type.equals("double")) {
                // Double slab uses a full block model
                model.addProperty("model", modelName + "_double");
            } else if (type.equals("top")) {
                model.addProperty("model", modelName + "_top");
            } else {
                model.addProperty("model", modelName);
            }

            variants.add(variantKey, model);
            variants.add(variantKeyWater, model.deepCopy());
        }

        blockstate.add("variants", variants);
        return blockstate.toString();
    }

    /**
     * Generate blockstate for doors
     */
    private String generateDoorBlockstate(String modelName) {
        JsonObject blockstate = new JsonObject();
        JsonObject variants = new JsonObject();

        String[] facings = {"east", "north", "south", "west"};
        String[] halves = {"lower", "upper"};
        String[] hinges = {"left", "right"};
        String[] opens = {"false", "true"};

        Map<String, Integer> yRotations = Map.of(
            "east", 0, "south", 90, "west", 180, "north", 270
        );

        for (String facing : facings) {
            for (String half : halves) {
                for (String hinge : hinges) {
                    for (String open : opens) {
                        String variantKey = "facing=" + facing + ",half=" + half + ",hinge=" + hinge + ",open=" + open + ",powered=false";
                        String variantKeyPowered = "facing=" + facing + ",half=" + half + ",hinge=" + hinge + ",open=" + open + ",powered=true";

                        JsonObject model = new JsonObject();

                        // Determine model suffix
                        String modelSuffix = "_" + half;
                        if (hinge.equals("right")) {
                            modelSuffix += "_hinge";
                        }
                        if (open.equals("true")) {
                            modelSuffix += "_open";
                        }

                        model.addProperty("model", modelName + modelSuffix);

                        // Calculate y rotation
                        int y = yRotations.get(facing);
                        if (open.equals("true")) {
                            if (hinge.equals("left")) {
                                y = (y + 90) % 360;
                            } else {
                                y = (y + 270) % 360;
                            }
                        }
                        if (y != 0) model.addProperty("y", y);

                        variants.add(variantKey, model);
                        variants.add(variantKeyPowered, model.deepCopy());
                    }
                }
            }
        }

        blockstate.add("variants", variants);
        return blockstate.toString();
    }

    /**
     * Generate blockstate for trapdoors
     */
    private String generateTrapdoorBlockstate(String modelName) {
        JsonObject blockstate = new JsonObject();
        JsonObject variants = new JsonObject();

        String[] facings = {"east", "north", "south", "west"};
        String[] halves = {"bottom", "top"};
        String[] opens = {"false", "true"};

        Map<String, Integer> yRotations = Map.of(
            "east", 90, "south", 180, "west", 270, "north", 0
        );

        for (String facing : facings) {
            for (String half : halves) {
                for (String open : opens) {
                    String variantKey = "facing=" + facing + ",half=" + half + ",open=" + open + ",powered=false,waterlogged=false";
                    String variantKeyPowered = "facing=" + facing + ",half=" + half + ",open=" + open + ",powered=true,waterlogged=false";
                    String variantKeyWater = "facing=" + facing + ",half=" + half + ",open=" + open + ",powered=false,waterlogged=true";
                    String variantKeyBoth = "facing=" + facing + ",half=" + half + ",open=" + open + ",powered=true,waterlogged=true";

                    JsonObject model = new JsonObject();

                    // Determine model suffix
                    String modelSuffix = "";
                    if (half.equals("top") && open.equals("false")) {
                        modelSuffix = "_top";
                    } else if (open.equals("true")) {
                        modelSuffix = "_open";
                    } else {
                        modelSuffix = "_bottom";
                    }

                    model.addProperty("model", modelName + modelSuffix);

                    int y = yRotations.get(facing);
                    if (y != 0) model.addProperty("y", y);

                    variants.add(variantKey, model);
                    variants.add(variantKeyPowered, model.deepCopy());
                    variants.add(variantKeyWater, model.deepCopy());
                    variants.add(variantKeyBoth, model.deepCopy());
                }
            }
        }

        blockstate.add("variants", variants);
        return blockstate.toString();
    }

    /**
     * Generate blockstate for grates (simple cube)
     */
    private String generateGrateBlockstate(String modelName) {
        JsonObject blockstate = new JsonObject();
        JsonObject variants = new JsonObject();

        JsonObject model = new JsonObject();
        model.addProperty("model", modelName);

        variants.add("waterlogged=false", model);
        variants.add("waterlogged=true", model.deepCopy());

        blockstate.add("variants", variants);
        return blockstate.toString();
    }

    /**
     * Generate blockstate for bulbs (transparent full blocks with lit/powered states)
     * Copper bulbs are perfect for custom transparent blocks like leaves.
     */
    private String generateBulbBlockstate(String modelName) {
        JsonObject blockstate = new JsonObject();
        JsonObject variants = new JsonObject();

        String[] litValues = {"false", "true"};
        String[] poweredValues = {"false", "true"};

        for (String lit : litValues) {
            for (String powered : poweredValues) {
                String variantKey = "lit=" + lit + ",powered=" + powered;

                JsonObject model = new JsonObject();
                // Use the same model for all states - we don't want the bulb lighting behavior
                model.addProperty("model", modelName);

                variants.add(variantKey, model);
            }
        }

        blockstate.add("variants", variants);
        return blockstate.toString();
    }

    /**
     * Get the mechanic for a placed shaped block material
     */
    public ShapedBlockMechanic getMechanicByMaterial(Material material) {
        return mechanicByMaterial.get(material);
    }

    /**
     * Check if a material is a custom shaped block
     */
    public boolean isCustomShapedBlock(Material material) {
        return mechanicByMaterial.containsKey(material);
    }

    /**
     * Check if a material is used by the shaped block system (for vanilla prevention)
     */
    public boolean isShapedBlockMaterial(Material material) {
        return ShapedBlockType.fromMaterial(material) != null;
    }

    public List<String> getToolTypes() {
        return toolTypes;
    }

    /**
     * Get all registered shaped block mechanics
     */
    public Map<Material, ShapedBlockMechanic> getAllMechanics() {
        return new HashMap<>(mechanicByMaterial);
    }

    /**
     * Get the mechanic for a placed shaped block.
     */
    @Nullable
    public ShapedBlockMechanic getMechanicFromBlock(@NotNull Block block) {
        if (!isCustomShapedBlock(block.getType())) return null;
        PersistentDataContainer blockData = BlockHelpers.getPDC(block);
        String itemId = ShapedBlockMechanic.getItemId(blockData);
        Mechanic mechanic = itemId != null ? getMechanic(itemId) : null;
        return mechanic instanceof ShapedBlockMechanic shapedMechanic ? shapedMechanic : null;
    }

    /**
     * Whether any shaped block mechanics are registered.
     */
    public boolean hasCustomBlocks() {
        return !mechanicByMaterial.isEmpty();
    }
}
