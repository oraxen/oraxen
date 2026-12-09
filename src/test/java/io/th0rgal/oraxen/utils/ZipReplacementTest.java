package io.th0rgal.oraxen.utils;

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

import static org.junit.jupiter.api.Assertions.*;

class ZipReplacementTest {
    @TempDir
    Path temporaryDirectory;

    @Test
    void failedBuildKeepsPreviousPackAndClosesUnreadInputs() throws Exception {
        Path output = temporaryDirectory.resolve("pack.zip");
        byte[] mcmeta = "{\"pack\":{}}".getBytes(StandardCharsets.UTF_8);
        ZipUtils.writeZip(output, List.of(new VirtualFile("", "pack.mcmeta", new ByteArrayInputStream(mcmeta))), 9, "",
                false);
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

        assertThrows(IOException.class, () -> ZipUtils.writeZip(output, broken, 9, "", false));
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
        assertThrows(IOException.class, () -> ZipUtils.writeZip(output, missing, 9, "", false));
        assertFalse(Files.exists(output));
    }
}
