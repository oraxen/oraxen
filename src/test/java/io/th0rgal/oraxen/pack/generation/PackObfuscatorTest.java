package io.th0rgal.oraxen.pack.generation;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import io.th0rgal.oraxen.utils.VirtualFile;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PackObfuscatorTest {

    @Test
    void filtersRemainLastAndImplicitEquipmentTexturesKeepTheirPaths() {
        List<VirtualFile> files = new ArrayList<>(List.of(
                file("assets/test/atlases/blocks.json", """
                        {"sources":[{"type":"directory","source":"item","prefix":"item/"},
                        {"type":"filter","pattern":{"namespace":"test","path":"item/hidden"}}]}
                        """),
                file("assets/test/textures/item/hidden.png", "png"),
                file("assets/test/equipment/armor.json", "{\"layers\":{\"humanoid\":[{\"texture\":\"test:armor\"}]}}"),
                file("assets/test/textures/entity/equipment/humanoid/armor.png", "png")));

        PackObfuscator.obfuscate(files, "FULL", false);

        assertTrue(files.stream().anyMatch(file -> file.getPath().equals("assets/test/textures/entity/equipment/humanoid/armor.png")));
        JsonObject atlas = files.getFirst().toJsonObject();
        var sources = atlas.getAsJsonArray("sources");
        assertEquals(2, sources.size());
        assertEquals("filter", sources.get(1).getAsJsonObject().get("type").getAsString());
        assertEquals("test:armor", files.get(2).toJsonObject().getAsJsonObject("layers")
                .getAsJsonArray("humanoid").get(0).getAsJsonObject().get("texture").getAsString());
    }

    @Test
    void textureValuesPreferTextureKeysWhenModelAndTextureSharePath() throws Exception {
        List<VirtualFile> files = new ArrayList<>();
        files.add(file("assets/oraxen/models/default/sword.json", """
                {
                  "parent": "item/generated",
                  "textures": {
                    "layer0": "default/sword"
                  }
                }
                """));
        files.add(file("assets/oraxen/textures/default/sword.png", "png"));

        PackObfuscator.obfuscate(files, "SIMPLE", false);

        VirtualFile modelFile = files.stream()
                .filter(file -> file.getPath().contains("/models/"))
                .findFirst()
                .orElseThrow();
        String modelContent = new String(modelFile.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        JsonObject model = JsonParser.parseString(modelContent).getAsJsonObject();
        String layer0 = model.getAsJsonObject("textures").get("layer0").getAsString();

        assertTrue(layer0.startsWith("oraxen:t/"), layer0);
        assertNotEquals("default/sword", layer0);
    }

    @Test
    void arbitraryTextureObjectKeysPreferTextureKeys() throws Exception {
        List<VirtualFile> files = new ArrayList<>();
        files.add(file("assets/oraxen/models/default/sword.json", """
                {
                  "parent": "item/generated",
                  "textures": {
                    "end": "default/sword"
                  }
                }
                """));
        files.add(file("assets/oraxen/models/default/sword_ref.json", """
                {
                  "model": "default/sword"
                }
                """));
        files.add(file("assets/oraxen/textures/default/sword.png", "png"));

        PackObfuscator.obfuscate(files, "SIMPLE", false);

        VirtualFile modelFile = files.stream()
                .filter(file -> file.getPath().contains("/models/"))
                .filter(file -> {
                    try {
                        String content = new String(file.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
                        file.setInputStream(new ByteArrayInputStream(content.getBytes(StandardCharsets.UTF_8)));
                        return content.contains("\"textures\"");
                    } catch (Exception ignored) {
                        return false;
                    }
                })
                .findFirst()
                .orElseThrow();
        String modelContent = new String(modelFile.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        JsonObject model = JsonParser.parseString(modelContent).getAsJsonObject();
        String end = model.getAsJsonObject("textures").get("end").getAsString();

        assertTrue(end.startsWith("oraxen:t/"), end);
    }

    @Test
    void soundArrayValuesPreferSoundKeysWhenAssetsSharePath() throws Exception {
        List<VirtualFile> files = new ArrayList<>();
        files.add(file("assets/oraxen/sounds.json", """
                {
                  "default.sword": {
                    "sounds": [
                      "default/sword",
                      { "name": "default/sword" }
                    ]
                  }
                }
                """));
        files.add(file("assets/oraxen/models/default/sword.json", "{}"));
        files.add(file("assets/oraxen/textures/default/sword.png", "png"));
        files.add(file("assets/oraxen/sounds/default/sword.ogg", "ogg"));

        PackObfuscator.obfuscate(files, "SIMPLE", false);

        VirtualFile soundsFile = files.stream()
                .filter(file -> file.getPath().endsWith("/sounds.json"))
                .findFirst()
                .orElseThrow();
        String soundsContent = new String(soundsFile.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        JsonObject sounds = JsonParser.parseString(soundsContent).getAsJsonObject()
                .getAsJsonObject("default.sword");
        String arrayValue = sounds.getAsJsonArray("sounds").get(0).getAsString();
        String objectValue = sounds.getAsJsonArray("sounds").get(1).getAsJsonObject().get("name").getAsString();

        assertTrue(arrayValue.startsWith("oraxen:s/"), arrayValue);
        assertEquals(arrayValue, objectValue);
    }

    @Test
    void genericValuesPreferModelKeysWhenModelAndTextureSharePath() throws Exception {
        List<VirtualFile> files = new ArrayList<>();
        files.add(file("assets/oraxen/models/default/holder.json", """
                {
                  "custom_model": "default/sword"
                }
                """));
        files.add(file("assets/oraxen/models/default/sword.json", "{}"));
        files.add(file("assets/oraxen/textures/default/sword.png", "png"));

        PackObfuscator.obfuscate(files, "SIMPLE", false);

        String customModel = null;
        for (VirtualFile file : files) {
            if (!file.getPath().contains("/models/")) continue;
            String content = new String(file.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
            JsonObject json = JsonParser.parseString(content).getAsJsonObject();
            if (json.has("custom_model")) {
                customModel = json.get("custom_model").getAsString();
                break;
            }
        }

        assertTrue(customModel.startsWith("oraxen:m/"), customModel);
    }

    @Test
    void vanillaTextureOnlyOverridesKeepOriginalPathWhenUnreferenced() {
        List<VirtualFile> files = new ArrayList<>();
        files.add(file("assets/minecraft/textures/item/diamond_sword.png", "png"));
        files.add(file("assets/minecraft/textures/item/diamond_sword.png.mcmeta", "{}"));
        files.add(file("assets/minecraft/textures/default/sword.png", "png"));
        files.add(file("assets/oraxen/models/default/sword.json", """
                {
                  "textures": {
                    "layer0": "default/sword"
                  }
                }
                """));
        files.add(file("assets/oraxen/textures/default/sword.png", "png"));

        PackObfuscator.obfuscate(files, "SIMPLE", false);

        assertTrue(files.stream().anyMatch(file -> file.getPath().equals("assets/minecraft/textures/item/diamond_sword.png")));
        assertTrue(files.stream().anyMatch(file -> file.getPath().equals("assets/minecraft/textures/item/diamond_sword.png.mcmeta")));
        assertTrue(files.stream().anyMatch(file -> file.getPath().equals("assets/minecraft/textures/default/sword.png")));
    }

    @Test
    void knownTexturePropertyDoesNotFallBackToModelKey() throws Exception {
        List<VirtualFile> files = new ArrayList<>();
        files.add(file("assets/oraxen/models/default/holder.json", """
                {
                  "textures": {
                    "layer0": "default/model_only"
                  }
                }
                """));
        files.add(file("assets/oraxen/models/default/model_only.json", "{}"));

        PackObfuscator.obfuscate(files, "SIMPLE", false);

        String layer0 = null;
        for (VirtualFile file : files) {
            if (!file.getPath().contains("/models/")) continue;
            String content = new String(file.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
            JsonObject json = JsonParser.parseString(content).getAsJsonObject();
            if (json.has("textures")) {
                layer0 = json.getAsJsonObject("textures").get("layer0").getAsString();
                break;
            }
        }

        assertEquals("default/model_only", layer0);
    }

    @Test
    void itemSelectWhenValuesAreNotRewrittenAsModelReferences() throws Exception {
        List<VirtualFile> files = new ArrayList<>();
        files.add(file("assets/minecraft/items/diamond_sword.json", """
                {
                  "model": {
                    "type": "minecraft:select",
                    "property": "minecraft:custom_model_data",
                    "cases": [
                      {
                        "when": "oraxen:sword",
                        "model": {
                          "type": "minecraft:model",
                          "model": "oraxen:sword"
                        }
                      }
                    ]
                  }
                }
                """));
        files.add(file("assets/oraxen/models/sword.json", "{}"));

        PackObfuscator.obfuscate(files, "SIMPLE", false);

        VirtualFile itemFile = files.stream()
                .filter(file -> file.getPath().equals("assets/minecraft/items/diamond_sword.json"))
                .findFirst()
                .orElseThrow();
        String content = new String(itemFile.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        JsonObject item = JsonParser.parseString(content).getAsJsonObject();
        JsonObject selectCase = item.getAsJsonObject("model").getAsJsonArray("cases").get(0).getAsJsonObject();
        String when = selectCase.get("when").getAsString();
        String model = selectCase.getAsJsonObject("model").get("model").getAsString();

        assertEquals("oraxen:sword", when);
        assertTrue(model.startsWith("oraxen:m/"), model);
    }

    @Test
    void vanillaSoundOnlyOverridesKeepOriginalPathWhenUnreferenced() {
        List<VirtualFile> files = new ArrayList<>();
        files.add(file("assets/minecraft/sounds/item/trident/throw.ogg", "ogg"));
        files.add(file("assets/minecraft/sounds/custom/sound.ogg", "ogg"));
        files.add(file("assets/oraxen/sounds.json", """
                {
                  "custom.sound": {
                    "sounds": ["custom/sound"]
                  }
                }
                """));
        files.add(file("assets/oraxen/sounds/custom/sound.ogg", "ogg"));

        PackObfuscator.obfuscate(files, "SIMPLE", false);

        assertTrue(files.stream().anyMatch(file -> file.getPath().equals("assets/minecraft/sounds/item/trident/throw.ogg")));
        assertTrue(files.stream().anyMatch(file -> file.getPath().equals("assets/minecraft/sounds/custom/sound.ogg")));
        assertTrue(files.stream().anyMatch(file -> file.getPath().startsWith("assets/oraxen/sounds/s/")));
    }

    @Test
    void soundEventIdsAreNotRewrittenAsRawSoundResources() throws Exception {
        List<VirtualFile> files = new ArrayList<>();
        files.add(file("assets/oraxen/sounds.json", """
                {
                  "custom.sound": {
                    "sounds": ["custom/sound"]
                  }
                }
                """));
        files.add(file("assets/oraxen/sounds/custom/sound.ogg", "ogg"));
        files.add(file("data/oraxen/jukebox_song/custom_sound.json", """
                {
                  "sound_event": {
                    "sound_id": "oraxen:custom/sound"
                  }
                }
                """));

        PackObfuscator.obfuscate(files, "SIMPLE", false);

        VirtualFile songFile = files.stream()
                .filter(file -> file.getPath().equals("data/oraxen/jukebox_song/custom_sound.json"))
                .findFirst()
                .orElseThrow();
        String content = new String(songFile.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        JsonObject song = JsonParser.parseString(content).getAsJsonObject();
        String soundId = song.getAsJsonObject("sound_event").get("sound_id").getAsString();

        assertEquals("oraxen:custom/sound", soundId);
    }

    @Test
    void soundsJsonTypeEventNamesAreNotRewrittenAsRawSoundResources() throws Exception {
        List<VirtualFile> files = new ArrayList<>();
        files.add(file("assets/oraxen/sounds.json", """
                {
                  "custom.alias": {
                    "sounds": [
                      { "name": "custom/sound", "type": "event" },
                      { "name": "custom/sound" }
                    ]
                  }
                }
                """));
        files.add(file("assets/oraxen/sounds/custom/sound.ogg", "ogg"));

        PackObfuscator.obfuscate(files, "SIMPLE", false);

        VirtualFile soundsFile = files.stream()
                .filter(file -> file.getPath().endsWith("/sounds.json"))
                .findFirst()
                .orElseThrow();
        String soundsContent = new String(soundsFile.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        JsonObject sounds = JsonParser.parseString(soundsContent).getAsJsonObject()
                .getAsJsonObject("custom.alias");
        JsonObject eventReference = sounds.getAsJsonArray("sounds").get(0).getAsJsonObject();
        JsonObject rawSoundReference = sounds.getAsJsonArray("sounds").get(1).getAsJsonObject();

        assertEquals("custom/sound", eventReference.get("name").getAsString());
        assertTrue(rawSoundReference.get("name").getAsString().startsWith("oraxen:s/"));
    }

    @Test
    void typeEventNamesDoNotMarkVanillaSoundOverridesAsReferenced() {
        List<VirtualFile> files = new ArrayList<>();
        files.add(file("assets/minecraft/sounds.json", """
                {
                  "custom.alias": {
                    "sounds": [
                      { "name": "minecraft:item/trident/throw", "type": "minecraft:event" }
                    ]
                  }
                }
                """));
        files.add(file("assets/minecraft/sounds/item/trident/throw.ogg", "ogg"));

        PackObfuscator.obfuscate(files, "SIMPLE", false);

        assertTrue(files.stream().anyMatch(file -> file.getPath().equals("assets/minecraft/sounds/item/trident/throw.ogg")));
    }

    @Test
    void vanillaModelOnlyOverridesKeepOriginalPathWhenUnreferenced() {
        List<VirtualFile> files = new ArrayList<>();
        files.add(file("assets/minecraft/models/custom/override.json", "{}"));
        files.add(file("assets/oraxen/models/default/holder.json", """
                {
                  "model": "default/model"
                }
                """));
        files.add(file("assets/oraxen/models/default/model.json", "{}"));

        PackObfuscator.obfuscate(files, "SIMPLE", false);

        assertTrue(files.stream().anyMatch(file -> file.getPath().equals("assets/minecraft/models/custom/override.json")));
        assertTrue(files.stream().anyMatch(file -> file.getPath().startsWith("assets/oraxen/models/m/")));
    }

    @Test
    void namespaceNamesMatchingResourceDirectoriesUseCorrectResourcePath() throws Exception {
        List<VirtualFile> files = new ArrayList<>();
        files.add(file("assets/textures/models/custom/item.json", """
                {
                  "textures": {
                    "layer0": "custom/item"
                  }
                }
                """));
        files.add(file("assets/textures/textures/custom/item.png", "png"));

        PackObfuscator.obfuscate(files, "SIMPLE", false);

        VirtualFile modelFile = files.stream()
                .filter(file -> file.getPath().contains("/models/"))
                .findFirst()
                .orElseThrow();
        String content = new String(modelFile.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        String layer0 = JsonParser.parseString(content).getAsJsonObject()
                .getAsJsonObject("textures").get("layer0").getAsString();

        assertTrue(layer0.startsWith("textures:t/"), layer0);
    }

    @Test
    void dataPackJsonUsesDataNamespaceForBareResourceReferences() throws Exception {
        List<VirtualFile> files = new ArrayList<>();
        files.add(file("data/oraxen/custom/entry.json", """
                {
                  "model": "default/model"
                }
                """));
        files.add(file("assets/oraxen/models/default/model.json", "{}"));
        files.add(file("assets/minecraft/models/default/model.json", "{}"));

        PackObfuscator.obfuscate(files, "SIMPLE", false);

        VirtualFile dataFile = files.stream()
                .filter(file -> file.getPath().equals("data/oraxen/custom/entry.json"))
                .findFirst()
                .orElseThrow();
        String content = new String(dataFile.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        String model = JsonParser.parseString(content).getAsJsonObject().get("model").getAsString();

        assertTrue(model.startsWith("oraxen:m/"), model);
    }

    @Test
    void namePropertiesOutsideSoundsJsonCanRewriteModelReferences() throws Exception {
        List<VirtualFile> files = new ArrayList<>();
        files.add(file("assets/oraxen/models/default/holder.json", """
                {
                  "name": "default/model"
                }
                """));
        files.add(file("assets/oraxen/models/default/model.json", "{}"));

        PackObfuscator.obfuscate(files, "SIMPLE", false);

        String name = null;
        for (VirtualFile file : files) {
            if (!file.getPath().contains("/models/")) continue;
            String content = new String(file.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
            JsonObject json = JsonParser.parseString(content).getAsJsonObject();
            if (json.has("name")) {
                name = json.get("name").getAsString();
                break;
            }
        }

        assertTrue(name.startsWith("oraxen:m/"), name);
    }

    @Test
    void atlasSinglesAreOnlyAddedToBlocksAtlas() throws Exception {
        List<VirtualFile> files = new ArrayList<>();
        files.add(file("assets/minecraft/atlases/blocks.json", "{\"sources\":[]}"));
        files.add(file("assets/minecraft/atlases/paintings.json", "{\"sources\":[]}"));
        files.add(file("assets/oraxen/models/default/sword.json", """
                {
                  "textures": {
                    "layer0": "default/sword"
                  }
                }
                """));
        files.add(file("assets/oraxen/textures/default/sword.png", "png"));

        PackObfuscator.obfuscate(files, "SIMPLE", false);

        int blocksSources = -1;
        int paintingsSources = -1;
        JsonObject blocksSource = null;
        for (VirtualFile file : files) {
            String path = file.getPath();
            if (!path.endsWith("/atlases/blocks.json") && !path.endsWith("/atlases/paintings.json")) continue;
            String content = new String(file.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
            int sources = JsonParser.parseString(content).getAsJsonObject().getAsJsonArray("sources").size();
            if (path.endsWith("/atlases/blocks.json")) {
                JsonObject atlas = JsonParser.parseString(content).getAsJsonObject();
                blocksSources = sources;
                blocksSource = atlas.getAsJsonArray("sources").get(0).getAsJsonObject();
            }
            if (path.endsWith("/atlases/paintings.json")) paintingsSources = sources;
        }

        assertEquals(1, blocksSources);
        assertTrue(blocksSource.get("resource").getAsString().startsWith("oraxen:t/"));
        assertTrue(blocksSource.get("sprite").getAsString().startsWith("oraxen:t/"));
        assertEquals(0, paintingsSources);
    }

    @Test
    void nonBlockAtlasSinglesAreAddedForReferencedDirectories() throws Exception {
        List<VirtualFile> files = new ArrayList<>();
        files.add(file("assets/minecraft/atlases/paintings.json", """
                {
                  "sources": [
                    {
                      "type": "directory",
                      "source": "painting",
                      "prefix": "painting/"
                    }
                  ]
                }
                """));
        files.add(file("assets/minecraft/textures/painting/custom.png", "png"));
        files.add(file("assets/minecraft/textures/item/diamond_sword.png", "png"));

        PackObfuscator.obfuscate(files, "SIMPLE", false);

        VirtualFile atlasFile = files.stream()
                .filter(file -> file.getPath().endsWith("/atlases/paintings.json"))
                .findFirst()
                .orElseThrow();
        String content = new String(atlasFile.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        JsonObject atlas = JsonParser.parseString(content).getAsJsonObject();
        JsonObject addedSource = atlas.getAsJsonArray("sources").get(1).getAsJsonObject();

        assertEquals(2, atlas.getAsJsonArray("sources").size());
        assertTrue(addedSource.get("sprite").getAsString().startsWith("minecraft:t/"));
        assertTrue(addedSource.get("resource").getAsString().startsWith("minecraft:t/"));
        assertTrue(files.stream().anyMatch(file -> file.getPath().startsWith("assets/minecraft/textures/t/")));
        assertTrue(files.stream().anyMatch(file -> file.getPath().equals("assets/minecraft/textures/item/diamond_sword.png")));
    }

    @Test
    void atlasSingleSpriteKeepsOriginalLookupName() throws Exception {
        List<VirtualFile> files = new ArrayList<>();
        files.add(file("assets/minecraft/atlases/paintings.json", """
                {
                  "sources": [
                    {
                      "type": "single",
                      "resource": "painting/custom",
                      "sprite": "painting/lookup_name"
                    }
                  ]
                }
                """));
        files.add(file("assets/minecraft/textures/painting/custom.png", "png"));
        files.add(file("assets/minecraft/textures/painting/lookup_name.png", "png"));

        PackObfuscator.obfuscate(files, "SIMPLE", false);

        VirtualFile atlasFile = files.stream()
                .filter(file -> file.getPath().endsWith("/atlases/paintings.json"))
                .findFirst()
                .orElseThrow();
        String content = new String(atlasFile.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        JsonObject atlas = JsonParser.parseString(content).getAsJsonObject();
        JsonObject originalSource = atlas.getAsJsonArray("sources").get(0).getAsJsonObject();
        assertTrue(originalSource.get("resource").getAsString().startsWith("minecraft:t/"));
        assertEquals("painting/lookup_name", originalSource.get("sprite").getAsString());
        assertEquals(1, atlas.getAsJsonArray("sources").size());
        assertTrue(files.stream().anyMatch(file -> file.getPath().equals("assets/minecraft/textures/painting/lookup_name.png")));
    }

    @Test
    void structuralTypeValuesAreNotRewrittenWhenTheyMatchResourceKeys() throws Exception {
        List<VirtualFile> files = new ArrayList<>();
        files.add(file("assets/oraxen/atlases/blocks.json", """
                {
                  "sources": [
                    {
                      "type": "single",
                      "resource": "default/sword"
                    }
                  ]
                }
                """));
        files.add(file("assets/oraxen/models/single.json", "{}"));
        files.add(file("assets/oraxen/textures/default/sword.png", "png"));

        PackObfuscator.obfuscate(files, "SIMPLE", false);

        VirtualFile atlasFile = files.stream()
                .filter(file -> file.getPath().endsWith("/atlases/blocks.json"))
                .findFirst()
                .orElseThrow();
        String content = new String(atlasFile.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        JsonObject source = JsonParser.parseString(content).getAsJsonObject()
                .getAsJsonArray("sources").get(0).getAsJsonObject();

        assertEquals("single", source.get("type").getAsString());
        assertTrue(source.get("resource").getAsString().startsWith("oraxen:t/"));
    }

    @Test
    void overlayTexturesAndReferencesUseTheSameNamesAsTheirBase() {
        List<VirtualFile> files = new ArrayList<>();
        String model = "{\"textures\":{\"layer0\":\"custom:example\"}}";
        files.add(file("assets/custom/models/item/example.json", model));
        files.add(file("assets/custom/textures/example.png", "base"));
        files.add(file("version/assets/custom/models/item/example.json", model));
        files.add(file("version/assets/custom/textures/example.png", "overlay"));

        PackObfuscator.obfuscate(files, "FULL", false);

        VirtualFile baseModel = files.stream().filter(f -> f.getPath().startsWith("assets/")
                && f.getPath().endsWith(".json")).findFirst().orElseThrow();
        VirtualFile overlayModel = files.stream().filter(f -> f.getPath().startsWith("version/")
                && f.getPath().endsWith(".json")).findFirst().orElseThrow();
        String baseTexture = baseModel.toJsonObject().getAsJsonObject("textures").get("layer0").getAsString();
        assertEquals(baseTexture, overlayModel.toJsonObject().getAsJsonObject("textures").get("layer0").getAsString());
        String texturePath = "assets/" + baseTexture.replace(":", "/textures/") + ".png";
        assertTrue(files.stream().anyMatch(f -> f.getPath().equals(texturePath)));
        assertTrue(files.stream().anyMatch(f -> f.getPath().equals("version/" + texturePath)));
    }

    @Test
    void itemsAtlasDirectoryEntriesIncludeNonMinecraftNamespaces() throws Exception {
        List<VirtualFile> files = new ArrayList<>();
        files.add(file("assets/minecraft/atlases/items.json", """
                {
                  "sources": [
                    {
                      "type": "directory",
                      "source": "custom",
                      "prefix": "custom/"
                    }
                  ]
                }
                """));
        files.add(file("assets/oraxen/models/item/blade.json", """
                {
                  "parent": "item/generated",
                  "textures": {
                    "layer0": "oraxen:custom/blade"
                  }
                }
                """));
        files.add(file("assets/oraxen/textures/custom/blade.png", "png"));

        PackObfuscator.obfuscate(files, "SIMPLE", false);

        VirtualFile atlasFile = files.stream()
                .filter(file -> file.getPath().equals("assets/minecraft/atlases/items.json"))
                .findFirst()
                .orElseThrow();
        String content = new String(atlasFile.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        JsonObject atlas = JsonParser.parseString(content).getAsJsonObject();
        var sources = atlas.getAsJsonArray("sources");

        assertEquals(2, sources.size());
        JsonObject addedSource = sources.get(1).getAsJsonObject();
        assertTrue(addedSource.get("resource").getAsString().startsWith("oraxen:t/"));
        assertTrue(addedSource.get("sprite").getAsString().startsWith("oraxen:t/"));
    }

    private static VirtualFile file(String path, String content) {
        int slash = path.lastIndexOf('/');
        return new VirtualFile(path.substring(0, slash), path.substring(slash + 1),
                new ByteArrayInputStream(content.getBytes(StandardCharsets.UTF_8)));
    }
}
