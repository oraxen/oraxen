package io.th0rgal.oraxen.items;

import io.th0rgal.oraxen.utils.MinecraftVersion;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ItemComponentsTest {

    @Test
    void convertsLegacyEffectsToTicksWithoutChangingVanillaEffects() throws Exception {
        var translated = translate("1.21.11", """
                consumable:
                  animation: EAT
                  on_consume_effects:
                    - type: APPLY_EFFECTS
                      effects:
                        SPEED: {duration: 3, amplifier: 2, show_particles: false}
                death_protection:
                  death_effects:
                    - type: minecraft:apply_effects
                      effects: [{id: minecraft:regeneration, duration: 7}]
                """);
        assertEquals(Map.of("animation", "eat", "on_consume_effects", List.of(Map.of(
                "type", "minecraft:apply_effects", "effects", List.of(Map.of(
                        "id", "minecraft:speed", "duration", 60, "amplifier", 2,
                        "ambient", false, "show_particles", false, "show_icon", true))))),
                translated.values().get("consumable"));
        assertEquals(Map.of("death_effects", List.of(Map.of(
                "type", "minecraft:apply_effects", "effects", List.of(Map.of(
                        "id", "minecraft:regeneration", "duration", 7))))), translated.values().get("death_protection"));
    }

    @Test
    void migratesLegacyGearUsingTheTargetVersion() throws Exception {
        String yaml = """
                equippable: {slot: OFF_HAND, model: 'oraxen:shield', allowed_entity_types: ['#SKELETONS']}
                tool:
                  can_destroy_blocks_in_creative: false
                  rules:
                    - {materials: [STONE, andesite], tags: [logs, 'example:ore'], speed: 2}
                use_cooldown: {seconds: 2}
                jukebox_playable: {song_key: 'oraxen:welcome', show_in_tooltip: false}
                """;
        var old = translate("1.21.2", yaml).values();
        assertEquals(Map.of("slot", "offhand", "model", "oraxen:shield", "allowed_entities", "#minecraft:skeletons"),
                old.get("equippable"));
        assertEquals(Map.of("rules", List.of(
                Map.of("blocks", List.of("minecraft:stone", "minecraft:andesite"), "speed", 2, "correct_for_drops", false),
                Map.of("blocks", "#minecraft:logs", "speed", 2, "correct_for_drops", false),
                Map.of("blocks", "#example:ore", "speed", 2, "correct_for_drops", false))), old.get("tool"));
        assertEquals(Map.of("song", "oraxen:welcome", "show_in_tooltip", false), old.get("jukebox_playable"));

        var modern = translate("1.21.5", yaml).values();
        assertEquals(Map.of("slot", "offhand", "asset_id", "oraxen:shield", "allowed_entities", "#minecraft:skeletons"),
                modern.get("equippable"));
        assertEquals(Map.of("seconds", 2, "cooldown_group", "oraxen:test_item"), modern.get("use_cooldown"));
        assertEquals("oraxen:welcome", modern.get("jukebox_playable"));
        assertEquals(Map.of("hidden_components", List.of("minecraft:jukebox_playable")), modern.get("tooltip_display"));
    }

    @Test
    void expandsShorthandsAndNormalizesRemovalsOn26_3() throws Exception {
        var translated = translate("1.26.3", """
                MINECRAFT:RARITY: RARE
                repairable: [diamond]
                enchantable: 2
                damage_resistant: is_fire
                custom_model_data: 1.5
                unbreakable: true
                glider: false
                swing_animation: {duration: 4}
                attack_animation: {duration: 3}
                map_color: 123
                tooltip_display: [minecraft:enchantments]
                hide_tooltip: true
                unset_components: [MINECRAFT:SWING_ANIMATION, TOOL, map_color]
                """);
        var shorthands = new HashMap<>(translated.values());
        assertEquals(3, ((ConfigurationSection) shorthands.remove("attack_animation")).getInt("duration"));
        assertEquals(4, ((ConfigurationSection) shorthands.remove("interact_animation")).getInt("duration"));
        assertEquals(Map.of("rarity", "rare", "repairable", Map.of("items", List.of("diamond")),
                "enchantable", Map.of("value", 2), "damage_resistant", Map.of("types", "#minecraft:is_fire"),
                "custom_model_data", Map.of("floats", List.of(1.5)), "unbreakable", Map.of(),
                "tooltip_display", Map.of("hidden_components", List.of("minecraft:enchantments"), "hide_tooltip", true)),
                shorthands);
        assertEquals(Set.of("tool", "glider", "attack_animation", "interact_animation"), translated.removals());
        assertEquals(Map.of("hide_tooltip", false), translate("1.21.5", """
                tooltip_display: {hide_tooltip: false}
                hide_tooltip: true
                """).values().get("tooltip_display"));
    }

    private static ItemComponents.Translated translate(String version, String input) throws Exception {
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.loadFromString(input);
        return ItemComponents.translate(yaml.getValues(false), "test_item", new MinecraftVersion(version));
    }
}
