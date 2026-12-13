package io.th0rgal.oraxen.items;

import io.th0rgal.oraxen.OraxenPlugin;
import io.th0rgal.oraxen.api.OraxenItems;
import io.th0rgal.oraxen.configs.AppearanceMode;
import io.th0rgal.oraxen.configs.Settings;
import io.th0rgal.oraxen.mechanics.provided.gameplay.furniture.ArmorStandProperties;
import io.th0rgal.oraxen.mechanics.provided.gameplay.furniture.FurnitureFactory;
import io.th0rgal.oraxen.mechanics.provided.gameplay.furniture.FurnitureMechanic;
import io.th0rgal.oraxen.utils.*;
import io.th0rgal.oraxen.utils.logs.Logs;
import io.th0rgal.oraxen.utils.wrappers.AttributeWrapper;
import io.th0rgal.oraxen.utils.wrappers.EnchantmentWrapper;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.*;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.event.entity.EntityDamageEvent.DamageCause;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

import java.util.*;

public final class ItemProperties {

    private final ConfigurationSection section;
    private final Material type;
    private final OraxenMeta oraxenMeta;
    private final Map<String, ModelData> modelDatasById;
    private final ItemMigrator migrator;

    public ItemProperties(final ConfigurationSection section, final Material type, final OraxenMeta oraxenMeta,
            final Map<String, ModelData> modelDatasById) {
        this(section, type, oraxenMeta, modelDatasById, null);
    }

    public ItemProperties(final ConfigurationSection section, final Material type, final OraxenMeta oraxenMeta,
            final Map<String, ModelData> modelDatasById, final ItemMigrator migrator) {
        this.section = section;
        this.type = type;
        this.oraxenMeta = oraxenMeta;
        this.modelDatasById = modelDatasById;
        this.migrator = migrator;
    }

    public void applyBasic(final ItemBuilder item) {
        // if (section.contains("type"))
        // item.setType(Material.getMaterial(section.getString("type", "PAPER")));
        if (section.contains("lore"))
            item.setLore(section.getStringList("lore").stream().map(AdventureUtils::parseMiniMessage).toList());
        if (section.contains("unbreakable"))
            item.setUnbreakable(section.getBoolean("unbreakable", false));
        if (section.contains("unstackable"))
            item.setUnstackable(section.getBoolean("unstackable", false));
        if (section.contains("color"))
            item.setColor(Utils.toColor(section.getString("color", "#FFFFFF"), "item \"" + section.getName() + "\""));
        if (section.contains("trim_pattern"))
            item.setTrimPattern(Key.key(section.getString("trim_pattern", "")));
    }

    public void applyMiscAndVanilla(final ItemBuilder item, final ConfigurationSection mergedSection) {
        parseMiscOptions(item, mergedSection);
        parseVanillaSections(item, mergedSection);
    }

    private void parseMiscOptions(final ItemBuilder item, final ConfigurationSection mergedSection) {
        Set<DamageCause> invulnerable = EnumSet.noneOf(DamageCause.class);
        for (Object entry : mergedSection.getList("invulnerable", List.of())) {
            if (!(entry instanceof String name)) {
                Logs.logWarning("The invulnerable damage cause <blue>" + entry + "</blue> for the item <blue>" + section.getName() + "</blue> is invalid.");
                continue;
            }
            try {
                invulnerable.add(DamageCause.valueOf(name.trim().toUpperCase(Locale.ROOT)));
            } catch (IllegalArgumentException exception) {
                Logs.logWarning("The invulnerable damage cause <blue>" + name + "</blue> for the item <blue>" + section.getName() + "</blue> is invalid.");
            }
        }
        item.setInvulnerable(invulnerable);
        if (section.getBoolean("injectId", true))
            item.setCustomTag(OraxenItems.ITEM_ID, PersistentDataType.STRING, section.getName());
        oraxenMeta.setNoUpdate(mergedSection.getBoolean("no_auto_update", false));
        boolean enchantable = mergedSection.getBoolean("enchantable", true);
        // ItemUpdater cancels enchanting-table and anvil enchants for these items.
        // Paper rejects an enchantable component of 0, so the component itself is left untouched.
        oraxenMeta.setEnchantable(enchantable);
        if (mergedSection.isSet("glowing")) {
            String colorName = mergedSection.getString("glowing", "").toLowerCase(Locale.ROOT);
            NamedTextColor glowing = NamedTextColor.NAMES.value(colorName);
            if (glowing == null)
                Logs.logWarning("Glowing color <blue>" + colorName + "</blue> for <blue>" + section.getName() + "</blue> is invalid.");
            else if (!VersionUtil.atOrAbove("1.21.4"))
                Logs.logWarning("The glowing option for item \"<blue>" + section.getName() + "</blue>\" requires Minecraft 1.21.4+");
            else
                oraxenMeta.setGlowing(glowing);
        }
        if (mergedSection.isSet("craft_remainder")) {
            try {
                oraxenMeta.setCraftRemainder(ItemReference.parse(mergedSection.get("craft_remainder")));
            } catch (IllegalArgumentException exception) {
                Logs.logWarning("The craft_remainder for the item <blue>" + section.getName() + "</blue> is invalid because <blue>" + exception.getMessage() + "</blue>.");
            }
        }
        oraxenMeta.setExcludedFromInventory(mergedSection.getBoolean("excludeFromInventory", false));
        oraxenMeta.setExcludedFromCommands(mergedSection.getBoolean("excludeFromCommands", false));
        applyArmorStandModelProperties(mergedSection);
    }

    private void applyArmorStandModelProperties(ConfigurationSection section) {
        oraxenMeta.setArmorStandHeadScale(null);
        ConfigurationSection mechanicsSection = section.getConfigurationSection("mechanics");
        if (mechanicsSection == null) return;
        ConfigurationSection furnitureSection = OraxenYaml.getConfigurationSection(mechanicsSection, "furniture");
        if (furnitureSection == null || furnitureSection.isConfigurationSection("appearance")) return;
        FurnitureMechanic.FurnitureType furnitureType = furnitureSection.isSet("type")
                ? FurnitureMechanic.FurnitureType.getType(furnitureSection.getString("type", FurnitureMechanic.FurnitureType.DISPLAY_ENTITY.name()))
                : FurnitureFactory.defaultFurnitureType;
        if (furnitureType != FurnitureMechanic.FurnitureType.ARMOR_STAND) return;
        ConfigurationSection armorStandSection = OraxenYaml.getConfigurationSection(furnitureSection, "properties");
        if (armorStandSection == null) return;
        ArmorStandProperties properties = new ArmorStandProperties(armorStandSection);
        if (properties.hasScale())
            oraxenMeta.setArmorStandHeadScale(properties.getScale());
    }

    private ItemFlag resolveItemFlag(String configuredName) {
        if (configuredName == null || configuredName.isBlank()) return null;

        String name = configuredName.trim().toUpperCase(Locale.ROOT);
        List<String> candidates = switch (name) {
            case "HIDE_POTION_EFFECTS" -> List.of(name, "HIDE_ADDITIONAL_TOOLTIP");
            case "HIDE_ADDITIONAL_TOOLTIP" -> List.of(name, "HIDE_POTION_EFFECTS");
            default -> List.of(name);
        };
        for (String candidate : candidates) {
            try {
                return ItemFlag.valueOf(candidate);
            } catch (IllegalArgumentException ignored) {
                // Try the version-specific alias, if one exists.
            }
        }

        Logs.logWarning("Invalid item flag <blue>" + configuredName + "</blue> in item <blue>" + section.getName() + "</blue>, skipping.");
        return null;
    }

    @SuppressWarnings({ "unchecked", "deprecation" })
    private void parseVanillaSections(final ItemBuilder item, final ConfigurationSection section) {
        if (section.contains("ItemFlags")) {
            final List<String> itemFlags = section.getStringList("ItemFlags");
            for (final String itemFlag : itemFlags) {
                ItemFlag resolvedFlag = resolveItemFlag(itemFlag);
                if (resolvedFlag != null)
                    item.addItemFlags(resolvedFlag);
            }
        }
        if (section.contains("PotionEffects")) {
            final List<LinkedHashMap<String, Object>> potionEffects = (List<LinkedHashMap<String, Object>>) section.getList("PotionEffects", List.of());
            for (final Map<String, Object> serializedPotionEffect : potionEffects) {
                final PotionEffectType effect = PotionUtils.getEffectType((String) serializedPotionEffect.getOrDefault("type", ""));
                if (effect == null) {
                    Logs.logWarning("Invalid potion effect type <blue>" + serializedPotionEffect.get("type") + "</blue> in item <blue>" + section.getName() + "</blue>, skipping.");
                    continue;
                }
                final int duration = (int) serializedPotionEffect.getOrDefault("duration", 60);
                final int amplifier = (int) serializedPotionEffect.getOrDefault("amplifier", 0);
                final boolean ambient = (boolean) serializedPotionEffect.getOrDefault("ambient", true);
                final boolean particles = (boolean) serializedPotionEffect.getOrDefault("particles", true);
                final boolean icon = (boolean) serializedPotionEffect.getOrDefault("icon", true);
                item.addPotionEffect(new PotionEffect(effect, duration, amplifier, ambient, particles, icon));
            }
        }
        if (section.contains("PersistentData")) {
            if (!section.isList("PersistentData"))
                Logs.logWarning("PersistentData in item <blue>" + section.getName() + "</blue> must be a list, skipping.");
            for (final Object entry : section.getList("PersistentData", List.of())) {
                if (!addPersistentData(item, entry))
                    Logs.logWarning("Invalid PersistentData entry <blue>" + entry + "</blue> in item <blue>" + section.getName() + "</blue>, skipping.");
            }
        }
        parseAttributeModifiers(item, section);
        if (section.contains("Enchantments")) {
            final ConfigurationSection enchantSection = OraxenYaml.getConfigurationSection(section, "Enchantments");
            if (enchantSection == null) return;
            for (final String enchant : enchantSection.getKeys(false)) {
                final int level = enchantSection.getInt(enchant, 1);
                final NamespacedKey namespacedKey = NamespacedKey.fromString(enchant);
                if (namespacedKey == null) {
                    Logs.logWarning("The enchantment key <blue>" + enchant + "</blue> in the item <blue>" + section.getName() + "</blue> is invalid.");
                    continue;
                }
                final Enchantment enchantment = EnchantmentWrapper.getByKey(namespacedKey);
                if (enchantment == null)
                    Logs.logWarning("No enchantment was found for the key <blue>" + enchant + "</blue> in the item <blue>" + section.getName() + "</blue>.");
                else
                    item.addEnchant(enchantment, level);
            }
        }
    }

    @SuppressWarnings("unchecked")
    private static boolean addPersistentData(final ItemBuilder item, final Object entry) {
        if (!(entry instanceof Map<?, ?> data) || !(data.get("key") instanceof String key) || !key.contains(":")
                || !(data.get("type") instanceof String type))
            return false;
        final NamespacedKey namespacedKey = NamespacedKey.fromString(key);
        final Object value = data.get("value");
        final Object dataType;
        try {
            dataType = PersistentDataType.class.getDeclaredField(type).get(null);
        } catch (final IllegalAccessException | NoSuchFieldException e) {
            return false;
        }
        if (namespacedKey == null || !(dataType instanceof PersistentDataType<?, ?> persistentDataType)
                || !persistentDataType.getComplexType().isInstance(value))
            return false;
        item.addCustomTag(namespacedKey, (PersistentDataType<Object, Object>) persistentDataType, value);
        return true;
    }

    @SuppressWarnings("unchecked")
    private void parseAttributeModifiers(final ItemBuilder item, final ConfigurationSection section) {
        final ConfigurationSection attrSection = OraxenYaml.getConfigurationSection(section, "AttributeModifiers");
        if (attrSection != null) {
            if (!VersionUtil.atOrAbove("1.20.5")) {
                Logs.logWarning("The modern AttributeModifiers config format requires server 1.20.5+, so the item <blue>" + section.getName() + "</blue> was skipped.");
                return;
            }
            for (final String key : attrSection.getKeys(false)) {
                final ConfigurationSection modifierSection = OraxenYaml.getConfigurationSection(attrSection, key);
                if (modifierSection == null) continue;
                try {
                    final AttributeModifierEntry entry = AttributeModifierEntry.fromConfigSection(section.getName(), key, modifierSection);
                    if (entry != null) item.addAttributeEntry(entry);
                    else Logs.logWarning("The attribute modifier <blue>" + key + "</blue> in the item <blue>" + section.getName() + "</blue> is invalid.");
                } catch (final NoClassDefFoundError | NoSuchMethodError linkageError) {
                    Logs.logWarning("Modern attribute API unavailable for '<blue>" + key + "</blue>' in <blue>" + section.getName() + "</blue>, skipping");
                } catch (final Exception e) {
                    Logs.logWarning("Error parsing AttributeModifier '<blue>" + key + "</blue>' in <blue>" + section.getName() + "</blue>");
                    Logs.debug(e);
                }
            }
            return;
        }
        final List<Map<String, Object>> attributes = (List<Map<String, Object>>) section.getList("AttributeModifiers");
        if (attributes != null) {
            for (final Map<String, Object> attributeJson : attributes) {
                try {
                    attributeJson.putIfAbsent("uuid", UUID.randomUUID().toString());
                    attributeJson.putIfAbsent("name", "oraxen:modifier");
                    attributeJson.putIfAbsent("key", "oraxen:modifier");
                    final AttributeModifier attributeModifier = AttributeModifier.deserialize(attributeJson);
                    final Attribute attribute = AttributeWrapper.fromString((String) attributeJson.get("attribute"));
                    if (attribute != null) item.addAttributeModifiers(attribute, attributeModifier);
                    else Logs.logWarning("No attribute was found for the key <blue>" + attributeJson.get("attribute") + "</blue> in the item <blue>" + section.getName() + "</blue>.");
                } catch (final Exception e) {
                    Logs.logWarning("Error parsing AttributeModifiers in <blue>" + section.getName() + "</blue>");
                    Logs.debug(e);
                }
            }
        }
    }

    public void applyAppearance(final ItemBuilder item) {
        if (VersionUtil.atOrAbove("1.21.4")) {
            if (AppearanceMode.isItemPropertiesEnabled()) applyItemModelComponent(item);
            if (AppearanceMode.isModelDataIdsEnabled()) applyModelDataIds(item);
            if (AppearanceMode.isModelDataFloatEnabled()) {
                applyModelDataFloat(item);
                applyLegacyCustomModelData(item);
            }
        } else applyLegacyCustomModelData(item);
    }

    private void applyItemModelComponent(ItemBuilder item) {
        if (!oraxenMeta.hasPackInfos() || oraxenMeta.isExcludedFromItemModel() || ItemTemplate.isTemplate(section.getName())
                || item.hasItemModel() || item.hasComponent("item_model")) return;
        item.setItemModel(new NamespacedKey(OraxenPlugin.get(), section.getName()));
    }

    private void applyModelDataIds(ItemBuilder item) {
        if (oraxenMeta.isExcludedFromPredicates()) return;
        final String itemId = section != null ? section.getName() : null;
        if (itemId == null || itemId.isBlank()) return;
        item.setCustomModelDataStrings(List.of(new NamespacedKey(OraxenPlugin.get(), itemId).toString()));
    }

    private void applyModelDataFloat(ItemBuilder item) {
        if (oraxenMeta.isExcludedFromPredicates()) return;
        final Integer customModelData = resolveCustomModelData();
        if (customModelData != null) {
            item.setCustomModelDataFloats(List.of((float) customModelData));
            oraxenMeta.setCustomModelData(customModelData);
        }
    }

    private void applyLegacyCustomModelData(ItemBuilder item) {
        if (oraxenMeta.isExcludedFromPredicates()) return;
        final Integer customModelData = resolveCustomModelData();
        if (customModelData != null) {
            item.setCustomModelData(customModelData);
            oraxenMeta.setCustomModelData(customModelData);
        }
    }

    private Integer resolveCustomModelData() {
        final ModelData modelData = modelDatasById.get(section.getName());
        if (modelData != null)
            return modelData.getModelData();

        if (!oraxenMeta.hasPackInfos())
            return null;

        final Integer customModelData = ModelData.generateId(oraxenMeta.modelDataKey(section.getName()), type);
        if (migrator != null && section.isConfigurationSection("pack"))
            migrator.markConfigUpdated();

        if (!Settings.DISABLE_AUTOMATIC_MODEL_DATA.toBool()) {
            Optional.ofNullable(section.getConfigurationSection("pack"))
                    .ifPresent(packSection -> {
                        packSection.set("custom_model_data", customModelData);
                        OraxenYaml.invalidateKeyCache(packSection);
                    });
        }
        return customModelData;
    }
}
