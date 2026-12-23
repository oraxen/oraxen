package io.th0rgal.oraxen.pack.upload.hosts;

import com.sun.net.httpserver.HttpServer;
import io.th0rgal.oraxen.utils.MultipartBody;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LobfileTest {

    @Test
    void buildUploadFileName_appendsZipExtension() {
        assertEquals("Oraxen_1.21.4.zip", Lobfile.buildUploadFileName("Oraxen_1.21.4"));
    }

    @Test
    void buildUploadFileName_keepsExistingZipExtension() {
        assertEquals("Oraxen.zip", Lobfile.buildUploadFileName("Oraxen.zip"));
    }

    @Test
    void buildUploadFileName_sanitizesUnsafeCharacters() {
        assertEquals("Oraxen_Pack_1.21.4.zip", Lobfile.buildUploadFileName("Oraxen Pack/1.21.4"));
    }

    @Test
    void buildVersionedPackName_usesConfiguredBaseNameAndVersion() {
        Lobfile lobfile = new Lobfile("api-key", "Oraxen");

        assertEquals("Oraxen_1.21.4", lobfile.buildVersionedPackName("1.21.4"));
    }

    @Test
    void buildVersionedPackName_stripsZipExtensionFromConfiguredBaseName() {
        Lobfile lobfile = new Lobfile("api-key", "Oraxen.zip");

        assertEquals("Oraxen_1.21.4", lobfile.buildVersionedPackName("1.21.4"));
    }

    @Test
    void uploadPack_preservesPreviousUploadStateWhenReloadFails(@TempDir Path tempDir) throws IOException {
        AtomicInteger attempt = new AtomicInteger();
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/upload", exchange -> {
            exchange.getRequestBody().readAllBytes();
            boolean succeed = attempt.incrementAndGet() == 1;
            byte[] response = (succeed
                    ? "{\"success\":true,\"url\":\"https://lobfile.com/file/pack1.zip\"}"
                    : "{\"success\":false,\"error\":\"rate limited\"}").getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(succeed ? 200 : 500, response.length);
            exchange.getResponseBody().write(response);
            exchange.close();
        });
        server.start();
        try {
            Path firstPack = Files.writeString(tempDir.resolve("pack1.zip"), "pack-v1");
            Path secondPack = Files.writeString(tempDir.resolve("pack2.zip"), "pack-v2");
            Lobfile lobfile = new Lobfile("api-key", "Oraxen",
                    "http://127.0.0.1:" + server.getAddress().getPort() + "/upload",
                    () -> MultipartBody.create(tempDir));

            assertTrue(lobfile.uploadPack(firstPack.toFile()));
            String initialUrl = lobfile.getPackURL();
            String initialSha1 = lobfile.getOriginalSHA1();
            UUID initialUuid = lobfile.getPackUUID();
            assertEquals("https://lobfile.com/file/pack1.zip", initialUrl);
            assertNotNull(initialSha1);
            assertNotNull(initialUuid);

            assertFalse(lobfile.uploadPack(secondPack.toFile()));
            assertEquals(initialUrl, lobfile.getPackURL());
            assertEquals(initialSha1, lobfile.getOriginalSHA1());
            assertEquals(initialUuid, lobfile.getPackUUID());
        } finally {
            server.stop(0);
        }
    }
}
