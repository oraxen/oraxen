package io.th0rgal.oraxen.items;

import io.th0rgal.oraxen.compatibilities.provided.ecoitems.WrappedEcoItem;
import io.th0rgal.oraxen.compatibilities.provided.mmoitems.WrappedMMOItem;
import io.th0rgal.oraxen.compatibilities.provided.mythiccrucible.WrappedCrucibleItem;
import io.th0rgal.oraxen.configs.Settings;
import io.th0rgal.oraxen.utils.OraxenYaml;
import io.th0rgal.oraxen.utils.VersionUtil;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;

import java.util.HashMap;
import java.util.Map;

public final class ItemLoader {

    public static final Map<String, ModelData> MODEL_DATAS_BY_ID = new HashMap<>();

    private final OraxenMeta oraxenMeta;
    private final ConfigurationSection section;
    private final Material type;
    private final ItemMigrator migrator;
    private WrappedMMOItem mmoItem;
    private WrappedCrucibleItem crucibleItem;
    private WrappedEcoItem ecoItem;
    private ItemLoader templateItem;

    public ItemLoader(final ConfigurationSection section) {
        this(section, null);
    }

    ItemLoader(final ConfigurationSection section, final Map<String, ItemLoader> templates) {
        this.section = section;
        if (section.isString("template"))
            templateItem = templates == null ? ItemTemplate.getLoaderTemplate(section.getString("template"))
                    : templates.get(section.getString("template"));
        migrator = new ItemMigrator(section, resolveInheritedFurnitureType(templateItem));

        final ConfigurationSection crucibleSection = OraxenYaml.getConfigurationSection(section, "crucible");
        final ConfigurationSection mmoSection = OraxenYaml.getConfigurationSection(section, "mmoitem");
        final ConfigurationSection ecoItemSection = OraxenYaml.getConfigurationSection(section, "ecoitem");
        if (crucibleSection != null)
            crucibleItem = new WrappedCrucibleItem(crucibleSection);
        else if (section.isString("crucible_id"))
            crucibleItem = new WrappedCrucibleItem(section.getString("crucible_id"));
        else if (ecoItemSection != null)
            ecoItem = new WrappedEcoItem(ecoItemSection);
        else if (section.isString("ecoitem_id"))
            ecoItem = new WrappedEcoItem(section.getString("ecoitem_id"));
        else if (mmoSection != null)
            mmoItem = new WrappedMMOItem(mmoSection);

        Material material = OraxenYaml.getMaterial(section.getString("material", ""));
        if (material == null)
            material = usesTemplate() ? templateItem.type : Material.PAPER;
        type = material;

        // Each item gets its own OraxenMeta: templates are merged in by value, never shared
        // by reference, so sibling items cannot overwrite each other's pack info.
        oraxenMeta = new OraxenMeta();
        final ConfigurationSection mergedSection = mergeWithTemplateSection();
        final ConfigurationSection mergedPackSection = mergedSection != null
                ? mergedSection.getConfigurationSection("pack")
                : null;
        if (mergedPackSection != null)
            oraxenMeta.setPackInfos(mergedPackSection);
        ConfigurationSection appearance = OraxenYaml.getConfigurationSection(mergedSection, "appearance");
        if (appearance != null && supportsItemDefinitions())
            oraxenMeta.setAppearance(appearance);

        // Only an explicitly configured custom_model_data on the item itself is registered.
        // Template children deliberately do not inherit the template's number, otherwise every
        // sibling would resolve to the same one; they get an automatically assigned id instead.
        final ConfigurationSection packSection = section.getConfigurationSection("pack");
        if (packSection != null && packSection.isInt("custom_model_data"))
            MODEL_DATAS_BY_ID.put(section.getName(),
                    new ModelData(type, oraxenMeta.modelDataKey(section.getName()), packSection.getInt("custom_model_data")));
    }

    public static boolean supportsItemDefinitions() {
        return VersionUtil.atOrAbove("1.21.4") || Settings.MULTI_VERSION_PACKS.toBool();
    }

    public boolean usesMMOItems() {
        return crucibleItem == null && ecoItem == null && mmoItem != null && mmoItem.build() != null;
    }

    public boolean usesCrucibleItems() {
        return mmoItem == null && ecoItem == null && crucibleItem != null && crucibleItem.build() != null;
    }

    public boolean usesEcoItems() {
        return mmoItem == null && crucibleItem == null && ecoItem != null && ecoItem.build() != null;
    }

    public boolean usesTemplate() {
        return templateItem != null;
    }

    public ItemValidator.Result load() {
        final ItemBuilder item;

        if (usesCrucibleItems())
            item = new ItemBuilder(crucibleItem);
        else if (usesMMOItems())
            item = new ItemBuilder(mmoItem);
        else if (usesEcoItems())
            item = new ItemBuilder(ecoItem);
        else
            item = new ItemBuilder(type);

        if (usesTemplate())
            templateItem.validator().validate(item);
        return validator().validate(item);
    }

    private ItemValidator validator() {
        return new ItemValidator(section, mergeWithTemplateSection(), type, oraxenMeta, MODEL_DATAS_BY_ID, migrator);
    }

    private static String resolveInheritedFurnitureType(final ItemLoader template) {
        if (template == null)
            return null;
        final ConfigurationSection merged = template.mergeWithTemplateSection();
        if (merged == null)
            return null;
        final ConfigurationSection mechanics = OraxenYaml.getConfigurationSection(merged, "mechanics");
        final ConfigurationSection furniture = mechanics != null
                ? OraxenYaml.getConfigurationSection(mechanics, "furniture") : null;
        return furniture != null ? OraxenYaml.getString(furniture, "type") : null;
    }

    private ConfigurationSection mergeWithTemplateSection() {
        if (section == null || templateItem == null || templateItem.section == null)
            return section;

        return mergeTemplate(templateItem.mergeWithTemplateSection(), section);
    }

    public static ConfigurationSection mergeTemplate(ConfigurationSection template, ConfigurationSection section) {
        final ConfigurationSection merged = new YamlConfiguration().createSection(section.getName());
        OraxenYaml.copyConfigurationSection(template, merged);
        ConfigurationSection inherited = OraxenYaml.getConfigurationSection(merged, "appearance");
        ConfigurationSection child = OraxenYaml.getConfigurationSection(section, "appearance");
        // A complete model replaces the entire tree, even when the two sides use different syntax.
        if (inherited != null && child != null && (child.contains("type") || child.contains("model.type"))) {
            for (String key : inherited.getKeys(false))
                if (!OraxenMeta.ITEM_PROPERTIES.contains(key)) inherited.set(key, null);
            OraxenYaml.invalidateKeyCache(inherited);
        }
        OraxenYaml.copyConfigurationSection(section, merged);
        merged.set("injectId", true);
        OraxenYaml.invalidateKeyCache(merged);
        return merged;
    }

}
