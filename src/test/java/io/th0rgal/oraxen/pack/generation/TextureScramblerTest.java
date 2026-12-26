package io.th0rgal.oraxen.pack.generation;

import com.google.gson.JsonObject;
import io.th0rgal.oraxen.pack.generation.AtlasDependencyResolver.TextureRef;
import io.th0rgal.oraxen.utils.SemanticServerVersion;
import io.th0rgal.oraxen.utils.VirtualFile;
import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class TextureScramblerTest {
    private static final String IMAGE = "assets/test/textures/fruit.png";

    @Test
    void vanillaPaletteLookupRecoversEveryPixelAfterObfuscation() throws IOException {
        List<VirtualFile> files = example();
        BufferedImage original = ImageIO.read(new ByteArrayInputStream(png()));
        PackObfuscator.obfuscate(files, "FULL", false);
        assertEquals(1, TextureScrambler.scramble(files, SemanticServerVersion.parse("1.21.4")));

        JsonObject atlas = files.getFirst().toJsonObject();
        JsonObject source = atlas.getAsJsonArray("sources").get(0).getAsJsonObject();
        assertEquals("minecraft:paletted_permutations", source.get("type").getAsString());
        String base = source.getAsJsonArray("textures").get(0).getAsString();
        String sprite = files.get(1).toJsonObject().getAsJsonObject("textures").get("layer0").getAsString();
        assertTrue(sprite.startsWith(base + "_"));
        String target = source.getAsJsonObject("permutations").get(sprite.substring(base.length() + 1)).getAsString();

        Map<String, BufferedImage> images = new HashMap<>();
        for (VirtualFile file : files) {
            if (file.getPath().endsWith(".png")) images.put(file.getPath(), ImageIO.read(file.getInputStream()));
        }
        assertEquals(5, images.size());
        BufferedImage grid = images.get(TextureRef.parse(base).toPackFilePath());
        for (String folder : List.of("textures/", "textures/palettes/")) {
            BufferedImage keys = images.get(TextureRef.parse(source.get("palette_key").getAsString())
                    .toPackFilePath().replace("textures/", folder));
            BufferedImage shuffled = images.get(TextureRef.parse(target).toPackFilePath().replace("textures/", folder));
            assertFalse(java.util.Arrays.equals(original.getRGB(0, 0, 16, 16, null, 0, 16),
                    shuffled.getRGB(0, 0, 16, 16, null, 0, 16)));
            Map<Integer, Integer> palette = new HashMap<>();
            for (int i = 0; i < 256; i++) palette.put(keys.getRGB(i % 16, i / 16), shuffled.getRGB(i % 16, i / 16));
            for (int i = 0; i < 256; i++) {
                assertEquals(original.getRGB(i % 16, i / 16), palette.get(grid.getRGB(i % 16, i / 16)));
            }
        }
    }

    @Test
    void preservesRawGrayscaleSamples() throws IOException {
        List<VirtualFile> files = example();
        BufferedImage image = new BufferedImage(32, 32, BufferedImage.TYPE_BYTE_GRAY);
        for (int i = 0; i < 1024; i++) image.getRaster().setSample(i % 32, i / 32, 0, 14);
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        ImageIO.write(image, "png", bytes);
        files.getLast().setInputStream(new ByteArrayInputStream(bytes.toByteArray()));

        assertEquals(1, TextureScrambler.scramble(files, SemanticServerVersion.parse("26.4")));
        BufferedImage palette = ImageIO.read(files.getLast().getInputStream());
        assertEquals(14, palette.getRaster().getSample(0, 0, 0));
    }

    @Test
    void legacyPacksAndTexturesWithMetadataStayReadable() throws IOException {
        List<VirtualFile> files = example();
        assertEquals(0, TextureScrambler.scramble(files, SemanticServerVersion.parse("1.21.3")));
        files.addFirst(json(IMAGE + ".mcmeta", "{\"animation\":{}}"));
        assertEquals(0, TextureScrambler.scramble(files, SemanticServerVersion.parse("26.4")));
        assertArrayEquals(png(), files.getLast().getInputStream().readAllBytes());
    }

    private static List<VirtualFile> example() throws IOException {
        return new ArrayList<>(List.of(
                json("assets/minecraft/atlases/blocks.json", """
                        {"sources":[{"type":"single","resource":"test:fruit"}]}
                        """),
                json("assets/test/models/apple.json", """
                        {"textures":{"layer0":"test:fruit"}}
                        """),
                new VirtualFile("assets/test/textures", "fruit.png", new ByteArrayInputStream(png()))));
    }

    private static byte[] png() throws IOException {
        BufferedImage image = new BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB);
        for (int i = 0; i < 256; i++) image.setRGB(i % 16, i / 16, (i << 24) | (i * 12345));
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        ImageIO.write(image, "png", bytes);
        return bytes.toByteArray();
    }

    private static VirtualFile json(String path, String content) {
        int slash = path.lastIndexOf('/');
        return new VirtualFile(path.substring(0, slash), path.substring(slash + 1),
                new ByteArrayInputStream(content.getBytes(StandardCharsets.UTF_8)));
    }
}
