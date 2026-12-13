package io.th0rgal.oraxen.nms.handler.java21;

import com.google.gson.JsonParser;
import io.th0rgal.oraxen.utils.OraxenYaml;
import net.minecraft.SharedConstants;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.consume_effects.ApplyStatusEffectsConsumeEffect;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class ItemComponentCodecTest {

    @BeforeAll
    static void bootstrapMinecraft() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    void convertsNestedYamlWithoutCoercingMixedLists() throws Exception {
        assertEquals(JsonParser.parseString("""
                {"data":{"entries":[true, 2, 3.5, "text", {"nested":[4]}],"empty":[]}}
                """), OraxenYaml.toJson(yaml("""
                data:
                  entries: [true, 2, 3.5, text, {nested: [4]}]
                  empty: []
                """)));
    }

    @Test
    void decodesVanillaScalarsAndRegistryBackedEffects() throws Exception {
        var registries = RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY);
        assertEquals(Rarity.RARE, NMSHandler.decodeComponent(DataComponents.RARITY, "rare", registries).getOrThrow());
        assertTrue(NMSHandler.decodeComponent(DataComponents.RARITY, "not_a_rarity", registries).isError());
        var protection = NMSHandler.decodeComponent(DataComponents.DEATH_PROTECTION, yaml("""
                death_effects:
                  - type: minecraft:apply_effects
                    effects: [{id: minecraft:speed, duration: 60}]
                """), registries).getOrThrow();
        var effect = assertInstanceOf(ApplyStatusEffectsConsumeEffect.class, protection.deathEffects().getFirst());
        assertEquals(MobEffects.SPEED, effect.effects().getFirst().getEffect());
        assertEquals(60, effect.effects().getFirst().getDuration());
    }

    @Test
    void removesDefaultAndConfiguredComponentsWithoutRemovingBukkitData() {
        ItemStack item = new ItemStack(Items.DIAMOND_PICKAXE);
        assertTrue(item.has(DataComponents.TOOL));
        CompoundTag pdc = new CompoundTag();
        pdc.putString("oraxen:id", "example");
        CompoundTag original = new CompoundTag();
        original.put("PublicBukkitValues", pdc);
        original.putString("keep_on_merge", "original");
        original.putString("replace", "old");
        item.set(DataComponents.CUSTOM_DATA, CustomData.of(original));
        var configured = NMSHandler.decodeComponent(DataComponents.CUSTOM_DATA,
                Map.of("replace", "new", "PublicBukkitValues", Map.of("oraxen:id", "wrong")),
                RegistryAccess.EMPTY).getOrThrow();

        NMSHandler.applyComponents(item, Map.of("MINECRAFT:CUSTOM_DATA", configured), Set.of());
        CompoundTag merged = item.get(DataComponents.CUSTOM_DATA).copyTag();
        assertEquals(Set.of("PublicBukkitValues", "keep_on_merge", "replace"), merged.keySet());
        assertEquals("new", merged.getStringOr("replace", ""));
        assertEquals(pdc, merged.get("PublicBukkitValues"));

        NMSHandler.applyComponents(item, Map.of("rarity", Rarity.RARE, "custom_data", configured),
                Set.of("MINECRAFT:TOOL", "rarity", "custom_data", "unknown_component"));
        assertFalse(item.has(DataComponents.TOOL));
        assertFalse(item.has(DataComponents.RARITY));
        CompoundTag remaining = item.get(DataComponents.CUSTOM_DATA).copyTag();
        assertEquals(Set.of("PublicBukkitValues"), remaining.keySet());
        assertEquals(pdc, remaining.get("PublicBukkitValues"));
    }

    private static YamlConfiguration yaml(String input) throws Exception {
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.loadFromString(input);
        return yaml;
    }
}
