package io.th0rgal.oraxen.items;

import com.google.gson.JsonParser;
import io.th0rgal.oraxen.pack.generation.ModelDefinitionGenerator;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class OraxenMetaTest {

    @Test
    void directAppearanceKeepsNestedModelsAndSeparatesRootProperties() throws Exception {
        var appearance = new YamlConfiguration();
        appearance.loadFromString("""
                type: range_dispatch
                property: count
                normalize: false
                entries:
                  - threshold: 8
                    model: {type: model, model: camping:item/snack_pouch}
                fallback: {type: empty}
                swap_animation_scale: 0.25
                """);
        var meta = new OraxenMeta();
        meta.setAppearance(appearance);
        assertTrue(meta.hasPackInfos());
        assertEquals(JsonParser.parseString("""
                {"swap_animation_scale":0.25,"model":{"type":"range_dispatch","property":"count","normalize":false,
                 "entries":[{"threshold":8,"model":{"type":"model","model":"camping:item/snack_pouch"}}],
                 "fallback":{"type":"empty"}}}
                """), new ModelDefinitionGenerator(meta).toJSON());
    }

    @Test
    void fullDefinitionOverridesPackDefaultsAndKeepsSpecialRenderer() throws Exception {
        var item = new YamlConfiguration();
        item.loadFromString("""
                pack: {model: item/paper, oversized_in_gui: true, hand_animation_on_swap: false}
                appearance:
                  oversized_in_gui: false
                  model:
                    type: minecraft:special
                    base: minecraft:item/shield
                    model: {type: minecraft:shield}
                """);
        var meta = new OraxenMeta();
        meta.setPackInfos(item.getConfigurationSection("pack"));
        meta.setAppearance(item.getConfigurationSection("appearance"));
        assertEquals(JsonParser.parseString("""
                {"oversized_in_gui":false,"hand_animation_on_swap":false,
                 "model":{"type":"minecraft:special","base":"minecraft:item/shield","model":{"type":"minecraft:shield"}}}
                """), new ModelDefinitionGenerator(meta).toJSON());
    }

    @Test
    void childReplacesShorthandModelAndInheritsDisplaySettings() throws Exception {
        var items = new YamlConfiguration();
        items.loadFromString("""
                base:
                  appearance: {type: model, model: minecraft:item/paper, hand_animation_on_swap: false}
                child:
                  appearance:
                    model: {type: model, model: minecraft:item/emerald}
                """);
        var merged = ItemLoader.mergeTemplate(items.getConfigurationSection("base"), items.getConfigurationSection("child"));
        var meta = new OraxenMeta();
        meta.setAppearance(merged.getConfigurationSection("appearance"));
        assertEquals(JsonParser.parseString("""
                {"model":{"type":"model","model":"minecraft:item/emerald"},"hand_animation_on_swap":false}
                """), new ModelDefinitionGenerator(meta).toJSON());
    }

    @Test
    void savedModelDataDoesNotTurnAnAppearanceIntoALegacyModel() throws Exception {
        var items = new YamlConfiguration();
        items.loadFromString("""
                apple:
                  appearance: {type: model, model: minecraft:item/apple}
                  pack: {custom_model_data: 1000}
                legacy:
                  pack: {model: oraxen:apple}
                """);
        var apple = new OraxenMeta();
        apple.setPackInfos(items.getConfigurationSection("apple.pack"));
        apple.setAppearance(items.getConfigurationSection("apple.appearance"));
        var legacy = new OraxenMeta();
        legacy.setPackInfos(items.getConfigurationSection("legacy.pack"));
        assertFalse(apple.hasLegacyModel());
        assertTrue(legacy.hasLegacyModel());
        assertNotEquals(apple.modelDataKey("apple"), legacy.modelDataKey("legacy"));
    }

    @Test
    void singleTextureIsReadAsOneLayer() {
        assertEquals(List.of("icons/ruby"), layers("icons/ruby.png"));
    }

    @Test
    void repeatedLayersKeepTheirOrder() {
        assertEquals(List.of("icons/base", "icons/glint", "icons/base"),
                layers(List.of("icons/base", "icons/glint.png", "icons/base")));
    }

    private static List<String> layers(Object textures) {
        ConfigurationSection pack = new YamlConfiguration().createSection("ruby.Pack");
        pack.set("textures", textures);
        return OraxenMeta.readLayers(pack);
    }
}
