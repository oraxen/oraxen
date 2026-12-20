package io.th0rgal.oraxen.items;

import com.google.gson.JsonObject;
import io.th0rgal.oraxen.configs.Settings;
import io.th0rgal.oraxen.utils.OraxenYaml;
import io.th0rgal.oraxen.utils.logs.Logs;
import net.kyori.adventure.text.format.NamedTextColor;
import org.apache.commons.io.FilenameUtils;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.util.Vector;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class OraxenMeta {

    static final List<String> ITEM_PROPERTIES = List.of("oversized_in_gui", "hand_animation_on_swap", "swap_animation_scale");

    private Integer customModelData;
    private String modelName;
    private String guiModel;
    private String blockingModel;
    private String blockingTexture;
    private List<String> pullingModels;
    private List<String> pullingTextures;
    private String chargedModel;
    private String chargedTexture;
    private String fireworkModel;
    private String fireworkTexture;
    private String castModel;
    private String castTexture;
    private List<String> damagedModels;
    private List<String> damagedTextures;
    private List<String> layers;
    private Map<String, String> layersMap;
    private String parentModel;
    private String generatedModelPath = "";
    private JsonObject itemDefinition;
    private boolean generate_model;
    private boolean hasPackInfos = false;
    private boolean hasLegacyModel;
    private boolean excludedFromInventory = false;
    private boolean excludedFromCommands = false;
    private boolean noUpdate = false;
    private boolean enchantable = true;
    private NamedTextColor glowing;
    private boolean oversizedInGui = false;
    private boolean handAnimationOnSwap = true;
    private float swapAnimationScale = 1.0f;
    private boolean excludeFromPredicates = false;
    private boolean excludeFromItemModel = false;
    private Vector armorStandHeadScale;
    private ItemReference craftRemainder;
    private Map<String, String> additionalModels = new HashMap<>();

    public NamedTextColor getGlowing() {
        return glowing;
    }

    public void setGlowing(NamedTextColor glowing) {
        this.glowing = glowing;
    }

    @Nullable
    public ItemReference getCraftRemainder() {
        return craftRemainder;
    }

    public void setCraftRemainder(@Nullable ItemReference craftRemainder) {
        this.craftRemainder = craftRemainder;
    }

    public void setExcludedFromInventory(boolean excluded) {
        this.excludedFromInventory = excluded;
    }

    public boolean isExcludedFromInventory() {
        return excludedFromInventory;
    }

    public void setExcludedFromCommands(boolean excluded) {
        this.excludedFromCommands = excluded;
    }

    public boolean isExcludedFromCommands() {
        return excludedFromCommands;
    }

    public void setPackInfos(ConfigurationSection section) {
        this.hasPackInfos = true;
        this.modelName = readModelName(section, "model");
        this.guiModel = readModelName(section, "gui_model");
        this.blockingModel = readModelName(section, "blocking_model");
        this.castModel = readModelName(section, "cast_model");
        this.chargedModel = readModelName(section, "charged_model");
        this.fireworkModel = readModelName(section, "firework_model");
        this.pullingModels = section.isList("pulling_models")
                ? section.getStringList("pulling_models")
                : null;
        this.damagedModels = section.isList("damaged_models")
                ? section.getStringList("damaged_models")
                : null;

        // By adding the textures to pullingModels aswell,
        // we can use the same code for both pullingModels
        // and pullingTextures to add to the base-bow file predicates
        if (pullingModels == null && section.isList("pulling_textures")) {
            pullingTextures = section.getStringList("pulling_textures").stream()
                    .map(texture -> texture.replace(".png", "")).toList();
            pullingModels = pullingTextures;
        }

        if (chargedModel == null && section.isString("charged_texture")) {
            chargedTexture = section.getString("charged_texture").replace(".png", "");
            chargedModel = chargedTexture;
        }

        if (fireworkModel == null && section.isString("firework_texture")) {
            fireworkTexture = section.getString("firework_texture").replace(".png", "");
            fireworkModel = fireworkTexture;
        }

        if (castModel == null && section.isString("cast_texture")) {
            castTexture = section.getString("cast_texture").replace(".png", "");
            castModel = castTexture;
        }

        if (blockingModel == null && section.isString("blocking_texture")) {
            blockingTexture = section.getString("blocking_texture").replace(".png", "");
            blockingModel = blockingTexture;
        }

        if (damagedModels == null && section.isList("damaged_textures")) {
            damagedTextures = section.getStringList("damaged_textures").stream()
                    .map(texture -> texture.replace(".png", "")).toList();
            damagedModels = damagedTextures;
        }

        if (section.isList("textures") || section.isString("textures")) {
            this.layers = readLayers(section);
        } else if (section.isConfigurationSection("textures")) {
            ConfigurationSection texturesSection = section.getConfigurationSection("textures");
            assert texturesSection != null;
            Map<String, String> layersMap = new HashMap<>();
            texturesSection.getKeys(false)
                    .forEach(key -> layersMap.put(key, texturesSection.getString(key).replace(".png", "")));
            this.layersMap = layersMap;
        }

        // If not specified, check if a model or texture is set
        this.generate_model = section.getBoolean("generate_model", modelName == null || modelName.isEmpty());
        // A pack section may exist only to persist an appearance's numeric ID.
        hasLegacyModel = generate_model || section.isString("model") || section.contains("textures")
                || !OraxenYaml.isConfigurationSection(section.getParent(), "appearance");
        this.generatedModelPath = section.getString("generated_model_path", "");
        this.parentModel = section.getString("parent_model", "item/generated");

        // Item model definition settings (1.21.4+)
        this.oversizedInGui = section.getBoolean("oversized_in_gui", false);
        this.handAnimationOnSwap = section.getBoolean("hand_animation_on_swap", true);
        this.swapAnimationScale = (float) section.getDouble("swap_animation_scale", 1.0);

        // Per-item appearance system exclusions
        this.excludeFromPredicates = section.getBoolean("exclude_from_predicates", false);
        this.excludeFromItemModel = section.getBoolean("exclude_from_item_model", false);

        // Parse additional models map (Pack.models)
        // These are registered as oraxen:<itemId>/<key> -> <modelPath>
        if (section.isConfigurationSection("models")) {
            ConfigurationSection modelsSection = section.getConfigurationSection("models");
            if (modelsSection != null) {
                for (String key : modelsSection.getKeys(false)) {
                    String modelPath = modelsSection.getString(key);
                    if (modelPath != null) {
                        this.additionalModels.put(key, modelPath.replace(".json", ""));
                    }
                }
            }
        }

        if (generate_model && modelName != null && !modelName.matches("^[a-z0-9-_/]+$")) {
            Logs.logWarning("Item <blue>" + section.getParent().getName() + "</blue> is set to generate a model, but ItemID does not adhere to [a-z0-9-_].");
            Logs.logWarning("This will generate a malformed model.");
        }

    }

    // this might not be a very good function name
    private String readModelName(ConfigurationSection configSection, String configString) {
        String modelName = configSection.getString(configString);
        List<String> textures = readTextures(configSection);
        ConfigurationSection parent = configSection.getParent();
        modelName = modelName != null ? modelName
                : !textures.isEmpty() && parent != null && Settings.GENERATE_MODEL_BASED_ON_TEXTURE_PATH.toBool()
                ? FilenameUtils.getFullPath(textures.stream().findFirst().get()) + parent.getName()
                : null;

        if (modelName == null && configString.equals("model") && parent != null)
            return parent.getName();
        else if (modelName != null)
            return modelName.replace(".json", "");
        else
            return null;
    }

    public static List<String> readTextures(ConfigurationSection section) {
        String texture = section.isString("textures") ? section.getString("textures") : null;
        return texture != null ? List.of(texture) : section.getStringList("textures");
    }

    static List<String> readLayers(ConfigurationSection section) {
        return readTextures(section).stream().map(layer -> layer.replace(".png", "")).toList();
    }

    public boolean hasPackInfos() {
        return hasPackInfos || itemDefinition != null;
    }

    void setAppearance(ConfigurationSection appearance) {
        itemDefinition = parseAppearance(appearance);
    }

    @Nullable
    public static JsonObject parseAppearance(ConfigurationSection appearance) {
        boolean shorthand = appearance.contains("type");
        Object type = appearance.get(shorthand ? "type" : "model.type");
        if (!(type instanceof String name) || name.isBlank()) {
            Logs.logWarning("Ignoring " + appearance.getCurrentPath() + ". Expected type or model.type.");
            return null;
        }

        JsonObject definition;
        try {
            definition = OraxenYaml.toJson(appearance).getAsJsonObject();
        } catch (IllegalArgumentException e) {
            Logs.logWarning("Ignoring " + appearance.getCurrentPath() + ". " + e.getMessage());
            return null;
        }
        if (shorthand) {
            JsonObject model = definition;
            definition = new JsonObject();
            definition.add("model", model);
            for (String key : ITEM_PROPERTIES)
                if (model.has(key)) definition.add(key, model.remove(key));
        }
        return definition;
    }

    @Nullable
    public JsonObject getItemDefinition() {
        return itemDefinition;
    }

    // '@' is illegal in resource locations, so a pack.model can never alias an appearance.
    String modelDataKey(String itemId) {
        return itemDefinition == null ? modelName : "@appearance/" + itemId;
    }

    public OraxenMeta setCustomModelData(Integer customModelData) {
        this.customModelData = customModelData;
        return this;
    }

    @Nullable
    public Integer getCustomModelData() {
        return customModelData;
    }

    public OraxenMeta setModelName(String modelName) {
        this.modelName = modelName;
        this.hasLegacyModel = modelName != null;
        return this;
    }

    public OraxenMeta setNoUpdate(boolean noUpdate) {
        this.noUpdate = noUpdate;
        return this;
    }

    public void setEnchantable(boolean enchantable) {
        this.enchantable = enchantable;
    }

    public String getModelName() {
        return modelName;
    }

    public boolean hasLegacyModel() {
        return hasLegacyModel && modelName != null;
    }

    public boolean hasGuiModel() {
        return guiModel != null;
    }

    public String getGuiModel() {
        return guiModel;
    }

    public String getModelPath() {
        String[] pathElements = generatedModelPath.split(":");
        String path;
        if (pathElements.length > 1)
            path = "assets/" + pathElements[0] + "/models/" + pathElements[1];
        else
            path = "assets/minecraft/models/" + pathElements[0];
        if (path.endsWith("/"))
            path = path.substring(0, path.length() - 1);
        return path;
    }

    public static String getModelPath(String model) {
        String[] pathElements = model.split(":");
        String path;
        if (pathElements.length > 1)
            path = "assets/" + pathElements[0] + "/models/" + pathElements[1];
        else
            path = "assets/minecraft/models/" + pathElements[0];
        if (path.endsWith("/"))
            path = path.substring(0, path.length() - 1);
        return path;
    }

    public boolean hasBlockingModel() {
        return blockingModel != null;
    }

    public String getBlockingModel() {
        return blockingModel;
    }

    public boolean hasBlockingTexture() {
        return blockingTexture != null;
    }

    public String getBlockingTexture() {
        return blockingTexture;
    }

    public boolean hasCastModel() {
        return castModel != null;
    }

    public String getCastModel() {
        return castModel;
    }

    public boolean hasCastTexture() {
        return castTexture != null;
    }

    public String getCastTexture() {
        return castTexture;
    }

    public boolean hasChargedModel() {
        return chargedModel != null;
    }

    public String getChargedModel() {
        return chargedModel;
    }

    public boolean hasChargedTexture() {
        return chargedTexture != null;
    }

    public String getChargedTexture() {
        return chargedTexture;
    }

    public boolean hasFireworkModel() {
        return fireworkModel != null;
    }

    public String getFireworkModel() {
        return fireworkModel;
    }

    public boolean hasFireworkTexture() {
        return fireworkTexture != null;
    }

    public String getFireworkTexture() {
        return fireworkTexture;
    }

    public boolean hasPullingModels() {
        return pullingModels != null && !pullingModels.isEmpty();
    }

    public List<String> getPullingModels() {
        return pullingModels;
    }

    public boolean hasPullingTextures() {
        return pullingTextures != null && !pullingTextures.isEmpty();
    }

    public List<String> getPullingTextures() {
        return pullingTextures;
    }

    public boolean hasDamagedModels() {
        return damagedModels != null && !damagedModels.isEmpty();
    }

    public List<String> getDamagedModels() {
        return damagedModels;
    }

    public boolean hasDamagedTextures() {
        return damagedTextures != null && !damagedTextures.isEmpty();
    }

    public List<String> getDamagedTextures() {
        return damagedTextures;
    }

    public boolean hasLayers() {
        return layers != null && !layers.isEmpty();
    }

    public List<String> getLayers() {
        return layers != null ? layers : new ArrayList<>();
    }

    public boolean hasLayersMap() {
        return layersMap != null && !layersMap.isEmpty();
    }

    public Map<String, String> getLayersMap() {
        return layersMap;
    }

    public String getParentModel() {
        return parentModel;
    }

    public String getGeneratedModelPath() {
        if (generatedModelPath.isEmpty())
            return generatedModelPath;
        return generatedModelPath + (generatedModelPath.endsWith("/") ? "" : "/");
    }

    public void setArmorStandHeadScale(@Nullable Vector armorStandHeadScale) {
        this.armorStandHeadScale = armorStandHeadScale != null ? armorStandHeadScale.clone() : null;
    }

    public boolean hasArmorStandHeadScale() {
        return armorStandHeadScale != null;
    }

    @Nullable
    public Vector getArmorStandHeadScale() {
        return armorStandHeadScale != null ? armorStandHeadScale.clone() : null;
    }

    public boolean shouldGenerateModel() {
        return generate_model;
    }

    public boolean isNoUpdate() {
        return noUpdate;
    }

    public boolean isEnchantable() {
        return enchantable;
    }

    public boolean isOversizedInGui() {
        return oversizedInGui;
    }

    public boolean isHandAnimationOnSwap() {
        return handAnimationOnSwap;
    }

    public float getSwapAnimationScale() {
        return swapAnimationScale;
    }

    public boolean isExcludedFromPredicates() {
        return excludeFromPredicates;
    }

    public boolean isExcludedFromItemModel() {
        return excludeFromItemModel;
    }

    /**
     * Returns the map of additional models defined in Pack.models.
     * Keys are model aliases, values are model paths.
     * These will be registered as oraxen:&lt;itemId&gt;/&lt;key&gt; during pack generation.
     */
    public Map<String, String> getAdditionalModels() {
        return additionalModels;
    }

    /**
     * Checks if this item has additional models defined.
     */
    public boolean hasAdditionalModels() {
        return !additionalModels.isEmpty();
    }

    /**
     * Gets the model path for an additional model by its key.
     * @param key The model alias (e.g., "active", "stage1")
     * @return The model path, or null if not found
     */
    @Nullable
    public String getAdditionalModel(String key) {
        return additionalModels.get(key);
    }

}
