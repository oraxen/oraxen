package io.th0rgal.oraxen.utils;

import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.zip.ZipFile;

import static org.junit.jupiter.api.Assertions.*;

class ZipReplacementTest {
    @TempDir
    Path temporaryDirectory;

    @Test
    void replacementEscapesOnlyJsonStringsInTheClientPack() throws Exception {
        Path output = temporaryDirectory.resolve("pack.zip");
        String json = """
                {"chars":["0","\\uE001","🎵","\\\"\\\\\\n","\\\\u0041"],
                 "file":"a:b/c.png","height":40,"flags":[true,false,null,1.20e-3]}
                """;
        byte[] bytes = json.getBytes(StandardCharsets.UTF_8);
        List<String> paths = List.of("pack.mcmeta", "overlay/assets/test/font/default.json", "icon.png.mcmeta");
        List<VirtualFile> files = paths.stream()
                .map(path -> new VirtualFile("", path, new ByteArrayInputStream(bytes))).toList();
        ZipUtils.writeZip(output, files, 9, "", false, true);

        try (ZipFile zip = new ZipFile(output.toFile())) {
            for (String path : paths) {
                String encoded = new String(zip.getInputStream(zip.getEntry(path)).readAllBytes(), StandardCharsets.UTF_8);
                assertEquals(JsonParser.parseString(json), JsonParser.parseString(encoded));
                assertTrue(encoded.startsWith("{\"\\u0063\\u0068\\u0061\\u0072\\u0073\":[\"\\u0030\""));
                assertTrue(encoded.contains("\"\\ue001\",\"\\ud83c\\udfb5\""));
                assertTrue(encoded.contains("\"\\u0061\\u003a\\u0062\\u002f\\u0063\\u002e\\u0070\\u006e\\u0067\""));
                assertTrue(encoded.contains("[true,false,null,1.20e-3]"));
            }
        }
    }

    @Test
    void replacementPreservesGsonEscapesAndIgnoresQuotesInComments() throws Exception {
        Path output = temporaryDirectory.resolve("pack.zip");
        String model = """
                {/* 6" */"parent":"item/generated", // 12"
                 "credit":"Bob\\'s", # 8"
                 "label":'A "quoted" value', "url":"https://example.org/#test"}
                """;
        String path = "assets/test/models/item/example.json";
        var file = new VirtualFile("", path, new ByteArrayInputStream(model.getBytes(StandardCharsets.UTF_8)));
        ZipUtils.writeZip(output, List.of(file), 9, "", false, true);

        try (ZipFile zip = new ZipFile(output.toFile())) {
            String encoded = new String(zip.getInputStream(zip.getEntry(path)).readAllBytes(), StandardCharsets.UTF_8);
            assertEquals(JsonParser.parseString(model), JsonParser.parseString(encoded));
            assertTrue(encoded.contains("/* 6\" */"));
            assertTrue(encoded.contains("\\u0042\\u006f\\u0062\\u0027\\u0073"));
            assertFalse(encoded.contains("item/generated"));
        }
    }

    @Test
    void replacementPreservesBinaryAssetsAndDisabledModePreservesJson() throws Exception {
        Path output = temporaryDirectory.resolve("pack.zip");
        byte[] image = {0, '"', -1, '"'};
        byte[] json = "{\"pack\":{}}".getBytes(StandardCharsets.UTF_8);
        for (boolean enabled : List.of(false, true)) {
            ZipUtils.writeZip(output, List.of(
                    new VirtualFile("", "icon.png", new ByteArrayInputStream(image)),
                    new VirtualFile("", "pack.mcmeta", new ByteArrayInputStream(json))), 9, "", false, enabled);
            try (ZipFile zip = new ZipFile(output.toFile())) {
                assertArrayEquals(image, zip.getInputStream(zip.getEntry("icon.png")).readAllBytes());
                if (!enabled) assertArrayEquals(json, zip.getInputStream(zip.getEntry("pack.mcmeta")).readAllBytes());
            }
        }
    }

    @Test
    void failedBuildKeepsPreviousPackAndClosesUnreadInputs() throws Exception {
        Path output = temporaryDirectory.resolve("pack.zip");
        byte[] mcmeta = "{\"pack\":{}}".getBytes(StandardCharsets.UTF_8);
        ZipUtils.writeZip(output, List.of(new VirtualFile("", "pack.mcmeta", new ByteArrayInputStream(mcmeta))), 9, "",
                false, false);
        byte[] previous = Files.readAllBytes(output);
        AtomicBoolean unreadClosed = new AtomicBoolean();
        List<VirtualFile> broken = List.of(
                new VirtualFile("", "pack.mcmeta", new InputStream() {
                    @Override
                    public int read() throws IOException {
                        throw new IOException("unreadable");
                    }
                }),
                new VirtualFile("", "unread.json", new ByteArrayInputStream(new byte[0]) {
                    @Override
                    public void close() {
                        unreadClosed.set(true);
                    }
                }));

        assertThrows(IOException.class, () -> ZipUtils.writeZip(output, broken, 9, "", false, true));
        assertArrayEquals(previous, Files.readAllBytes(output));
        assertTrue(unreadClosed.get());
        try (var files = Files.list(temporaryDirectory)) {
            assertEquals(List.of(output), files.toList());
        }
    }

    @Test
    void missingInputFailsBuild() {
        Path output = temporaryDirectory.resolve("pack.zip");
        List<VirtualFile> missing = List.of(new VirtualFile("", "pack.mcmeta", (InputStream) null));
        assertThrows(IOException.class, () -> ZipUtils.writeZip(output, missing, 9, "", false, false));
        assertFalse(Files.exists(output));
    }
}
