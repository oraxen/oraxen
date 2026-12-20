package io.th0rgal.oraxen.pack.generation;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import io.th0rgal.oraxen.configs.Settings;
import io.th0rgal.oraxen.pack.generation.AtlasDependencyResolver.TextureRef;
import io.th0rgal.oraxen.utils.HashUtils;
import io.th0rgal.oraxen.utils.PlatformCapabilities;
import io.th0rgal.oraxen.utils.SemanticServerVersion;
import io.th0rgal.oraxen.utils.VirtualFile;
import io.th0rgal.oraxen.utils.logs.Logs;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.awt.image.WritableRaster;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

/** Replaces static model sprites with vanilla palette permutations after path obfuscation. */
final class TextureScrambler {
    private static final String NAMESPACE = "oraxen_scrambled";
    private static final String ROOT = "assets/" + NAMESPACE + "/textures/";
    private static final Set<String> ATLASES = Set.of("assets/minecraft/atlases/blocks.json",
            "assets/minecraft/atlases/items.json");

    private final Map<String, VirtualFile> images = new HashMap<>();
    private final Set<String> reservedPaths = new HashSet<>();
    private final Map<VirtualFile, JsonObject> models = new LinkedHashMap<>();
    private final Map<VirtualFile, JsonObject> atlases = new LinkedHashMap<>();
    private final Set<TextureRef> candidates = new HashSet<>();
    private final Set<TextureRef> excluded = new HashSet<>();
    private final Map<TextureRef, Sprite> sprites = new HashMap<>();
    private final Map<Integer, Grid> grids = new LinkedHashMap<>();
    private final List<VirtualFile> generated = new ArrayList<>();

    static void applyIfEnabled(List<VirtualFile> files, SemanticServerVersion target) {
        if (!Boolean.TRUE.equals(Settings.PACK_TEXTURE_SCRAMBLING.getValue())) return;
        int count = scramble(files, target);
        if (count > 0) Logs.logInfo("Scrambled <blue>" + count + "</blue> resource pack textures");
    }

    static int scramble(List<VirtualFile> files, SemanticServerVersion target) {
        if (!PlatformCapabilities.supportsModernItemDefinitions(target)) return 0;
        TextureScrambler pass = new TextureScrambler();
        if (!pass.index(files)) return 0;
        try {
            pass.encodeSprites();
        } catch (IOException exception) {
            throw new UncheckedIOException("Failed to encode scrambled textures", exception);
        }
        if (pass.sprites.isEmpty()) return 0;
        pass.atlases.forEach(pass::rewriteAtlas);
        pass.models.forEach(pass::rewriteModel);
        Set<String> replaced = new HashSet<>();
        pass.sprites.keySet().forEach(ref -> replaced.add(ref.toPackFilePath()));
        files.removeIf(file -> replaced.contains(file.getPath()));
        files.addAll(pass.generated);
        return pass.sprites.size();
    }

    private boolean index(List<VirtualFile> files) {
        Set<TextureRef> atlasSprites = new HashSet<>();
        for (VirtualFile file : files) {
            PackPipeline.AssetPath asset = PackPipeline.splitAssetPath(file.getPath());
            if (asset == null) continue;
            String path = asset.path();
            if (path.startsWith(ROOT)) return false;
            if (path.endsWith(".png") && path.contains("/textures/")) {
                // Overlay overrides, duplicates and images with metadata need their original lookup.
                if (!asset.prefix().isEmpty() || images.putIfAbsent(path, file) != null)
                    reservedPaths.add(path);
            } else if (path.endsWith(".png.mcmeta")) {
                reservedPaths.add(path.substring(0, path.length() - ".mcmeta".length()));
            } else if (path.endsWith(".json") && (path.contains("/models/") || path.contains("/font/")
                    || path.contains("/atlases/") || path.contains("/particles/"))) {
                JsonObject json = AtlasDependencyResolver.readJsonObjectNonDestructive(file);
                if (json == null) continue;
                if (ATLASES.contains(path)) {
                    if (!indexAtlas(json, atlasSprites)) return false;
                    atlases.put(file, json);
                } else if (path.matches("assets/[^/]+/models/.+\\.json") && json.has("textures")
                        && json.get("textures").isJsonObject()) {
                    models.put(file, json);
                    for (JsonElement value : json.getAsJsonObject("textures").asMap().values()) {
                        if (isTexture(value)) candidates.add(TextureRef.parse(value.getAsString()));
                        else if (value.isJsonObject()) excludeReferences(value);
                    }
                } else if (path.contains("/font/") || path.contains("/atlases/") || path.contains("/particles/")) {
                    excludeReferences(json);
                }
            }
        }
        images.keySet().removeAll(reservedPaths);
        candidates.retainAll(atlasSprites);
        candidates.removeAll(excluded);
        return !candidates.isEmpty();
    }

    private boolean indexAtlas(JsonObject atlas, Set<TextureRef> atlasSprites) {
        if (!atlas.has("sources") || !atlas.get("sources").isJsonArray()) return false;
        for (JsonElement element : atlas.getAsJsonArray("sources")) {
            if (!element.isJsonObject()) return false;
            JsonObject source = element.getAsJsonObject();
            if (!isTexture(source.get("type")) || !isTexture(source.get("resource"))) return false;
            String type = source.get("type").getAsString();
            if (!type.equals("single") && !type.equals("minecraft:single")) return false;
            TextureRef ref = TextureRef.parse(source.get("resource").getAsString());
            if (source.has("sprite")) {
                if (!isTexture(source.get("sprite"))) return false;
                TextureRef alias = TextureRef.parse(source.get("sprite").getAsString());
                if (!ref.equals(alias)) {
                    excluded.add(ref);
                    excluded.add(alias);
                }
            }
            atlasSprites.add(ref);
        }
        return true;
    }

    private static boolean isTexture(JsonElement value) {
        return value != null && value.isJsonPrimitive() && value.getAsJsonPrimitive().isString()
                && !value.getAsString().startsWith("#");
    }

    private void excludeReferences(JsonElement value) {
        if (value.isJsonObject()) value.getAsJsonObject().asMap().values().forEach(this::excludeReferences);
        else if (value.isJsonArray()) value.getAsJsonArray().forEach(this::excludeReferences);
        else if (isTexture(value)) excluded.add(TextureRef.parse(value.getAsString()));
    }

    private void encodeSprites() throws IOException {
        for (TextureRef ref : candidates.stream().sorted().toList()) {
            VirtualFile file = images.get(ref.toPackFilePath());
            // Vanilla models outside this pack can still reference the original sprite.
            if (file == null || AtlasDependencyResolver.isLikelyVanillaTexture(ref)
                    || ref.path().startsWith("entity/") || ref.path().startsWith("gui/")
                    || ref.path().startsWith("font/") || ref.path().startsWith("particle/")
                    || ref.path().startsWith("trims/") || ref.path().startsWith("palettes/")) continue;
            BufferedImage image = readSmallImage(file);
            if (image == null) continue;
            int size = image.getWidth();
            Grid grid = grids.get(size);
            if (grid == null) {
                grid = new Grid(size, ref.hashCode());
                grids.put(size, grid);
                BufferedImage base = grid.base();
                addImage(grid.name(), base, false);
                addImage(grid.key(), grid.shuffled(base), true);
            }
            String id = HashUtils.sha256(ref.toResourceLocation().getBytes(StandardCharsets.UTF_8)).substring(0, 24);
            Sprite sprite = new Sprite(grid, id);
            addImage(sprite.id(), grid.shuffled(image), true);
            sprites.put(ref, sprite);
        }
    }

    private static BufferedImage readSmallImage(VirtualFile file) throws IOException {
        byte[] content;
        try (InputStream input = file.getInputStream()) {
            if (input == null) throw new IOException("Cannot read " + file.getPath());
            content = input.readAllBytes();
        }
        file.setInputStream(new ByteArrayInputStream(content));
        if (content.length < 24) return null;
        ByteBuffer header = ByteBuffer.wrap(content);
        int size = header.getInt(16);
        if ((size != 16 && size != 32) || header.getInt(20) != size) return null;
        try {
            BufferedImage image = ImageIO.read(new ByteArrayInputStream(content));
            return image != null && image.getWidth() == size && image.getHeight() == size ? image : null;
        } catch (IOException | RuntimeException malformed) {
            return null;
        }
    }

    private void addImage(String path, BufferedImage image, boolean palette) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        ImageIO.write(image, "png", bytes);
        byte[] content = bytes.toByteArray();
        generated.add(new VirtualFile(ROOT, path + ".png", new ByteArrayInputStream(content)));
        // A single modern pack spans both palette roots. 26.3 moved them under textures/palettes/.
        if (palette) generated.add(new VirtualFile(ROOT + "palettes", path + ".png", new ByteArrayInputStream(content)));
    }

    private void rewriteAtlas(VirtualFile file, JsonObject atlas) {
        JsonArray sources = new JsonArray();
        Map<Grid, JsonObject> permutations = new LinkedHashMap<>();
        for (JsonElement element : atlas.getAsJsonArray("sources")) {
            String resource = element.getAsJsonObject().get("resource").getAsString();
            Sprite sprite = sprites.get(TextureRef.parse(resource));
            if (sprite == null) sources.add(element);
            else permutations.computeIfAbsent(sprite.grid(), ignored -> new JsonObject())
                    .addProperty(sprite.id(), NAMESPACE + ":" + sprite.id());
        }
        if (permutations.isEmpty()) return;
        permutations.forEach((grid, targets) -> {
            JsonObject source = new JsonObject();
            source.addProperty("type", "minecraft:paletted_permutations");
            JsonArray textures = new JsonArray();
            textures.add(NAMESPACE + ":" + grid.name());
            source.add("textures", textures);
            source.addProperty("palette_key", NAMESPACE + ":" + grid.key());
            source.add("permutations", targets);
            sources.add(source);
        });
        atlas.add("sources", sources);
        file.setInputStream(new ByteArrayInputStream(atlas.toString().getBytes(StandardCharsets.UTF_8)));
    }

    private void rewriteModel(VirtualFile file, JsonObject model) {
        boolean changed = false;
        for (Map.Entry<String, JsonElement> entry : model.getAsJsonObject("textures").entrySet()) {
            if (!isTexture(entry.getValue())) continue;
            Sprite sprite = sprites.get(TextureRef.parse(entry.getValue().getAsString()));
            if (sprite == null) continue;
            model.getAsJsonObject("textures").addProperty(entry.getKey(),
                    NAMESPACE + ":" + sprite.grid().name() + "_" + sprite.id());
            changed = true;
        }
        if (changed) file.setInputStream(new ByteArrayInputStream(model.toString().getBytes(StandardCharsets.UTF_8)));
    }

    private record Sprite(Grid grid, String id) {}

    // Every opaque base pixel identifies a coordinate. Shuffling the key and target by
    // the same order lets vanilla recover the exact RGBA value, including transparency.
    private static final class Grid {
        private final int size;
        private final List<Integer> order = new ArrayList<>();

        Grid(int size, int seed) {
            this.size = size;
            for (int i = 0; i < size * size; i++) order.add(i);
            Collections.shuffle(order, new Random(seed));
        }

        String name() { return "grid" + size; }
        String key() { return "key" + size; }

        BufferedImage base() {
            BufferedImage image = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
            for (int i = 0; i < size * size; i++) image.setRGB(i % size, i / size, 0xff000000 | i);
            return image;
        }

        BufferedImage shuffled(BufferedImage image) {
            // Copy native samples. getRGB converts grayscale to sRGB, changing the values Minecraft reads.
            WritableRaster source = image.getRaster();
            WritableRaster result = source.createCompatibleWritableRaster();
            Object pixel = null;
            for (int i = 0; i < order.size(); i++) {
                int original = order.get(i);
                pixel = source.getDataElements(original % size, original / size, pixel);
                result.setDataElements(i % size, i / size, pixel);
            }
            return new BufferedImage(image.getColorModel(), result, image.isAlphaPremultiplied(), null);
        }
    }
}
