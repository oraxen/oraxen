package io.th0rgal.oraxen.pack.upload.hosts;

import com.sun.net.httpserver.HttpServer;
import io.th0rgal.oraxen.pack.generation.PackVersion;
import io.th0rgal.oraxen.utils.HashUtils;
import io.th0rgal.oraxen.utils.logs.Logs;
import org.bukkit.configuration.MemoryConfiguration;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedStatic;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mockStatic;

class S3Test {
    @TempDir Path tempDir;
    private HttpServer server;
    private MemoryConfiguration config;
    private final List<Upload> uploads = new CopyOnWriteArrayList<>();
    private volatile int status = 200;
    private MockedStatic<Logs> logs;

    @BeforeEach
    void startServer() throws IOException {
        logs = mockStatic(Logs.class);
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            byte[] body = exchange.getRequestBody().readAllBytes();
            uploads.add(new Upload(exchange.getRequestMethod(), exchange.getRequestURI(), body,
                    exchange.getRequestHeaders().getFirst("Authorization"),
                    exchange.getRequestHeaders().getFirst("Content-Type")));
            exchange.getResponseHeaders().set("ETag", "\"not-a-sha1\"");
            exchange.sendResponseHeaders(status, -1);
            exchange.close();
        });
        server.start();
        config = new MemoryConfiguration();
        config.set("endpoint", "http://127.0.0.1:" + server.getAddress().getPort());
        config.set("access-key", "test-access");
        config.set("secret-key", "test-secret");
        config.set("bucket", "packs");
        config.set("region", "us-east-1");
        config.set("prefix", "/packs with spaces/café/");
        config.set("public-url", "https://cdn.example.com/");
    }

    @AfterEach
    void stopServer() {
        server.stop(0);
        logs.close();
    }

    @Test
    void uploadsSignedZipAndPublishesLocalHashAndEncodedCdnUrl() throws Exception {
        Path file = pack("resourcepack.zip", "first pack");
        S3 provider = new S3(config);
        assertTrue(provider.uploadPack(file.toFile()));
        String hash = HashUtils.bytesToHex(MessageDigest.getInstance("SHA-1").digest(Files.readAllBytes(file)));
        Upload upload = uploads.getFirst();
        assertEquals("PUT", upload.method());
        assertArrayEquals(Files.readAllBytes(file), upload.body());
        assertEquals("application/zip", upload.contentType());
        assertTrue(upload.authorization().startsWith("AWS4-HMAC-SHA256 Credential=test-access/"));
        assertTrue(upload.authorization().contains("/us-east-1/s3/aws4_request"));
        assertEquals("/packs/packs with spaces/café/pack-" + hash + ".zip", upload.uri().getPath());
        assertEquals("https://cdn.example.com/packs%20with%20spaces/caf%C3%A9/pack-" + hash + ".zip", provider.getPackURL());
        assertEquals(hash, provider.getOriginalSHA1());
        assertArrayEquals(MessageDigest.getInstance("SHA-1").digest(Files.readAllBytes(file)), provider.getSHA1());
        assertEquals(UUID.nameUUIDFromBytes(provider.getSHA1()), provider.getPackUUID());
    }

    @Test
    void versionsAndChangedContentsHaveDistinctKeysAndIdenticalUploadsReuseKeys() throws IOException {
        Path file = pack("resourcepack.zip", "same content");
        S3 provider = new S3(config);
        assertTrue(provider.uploadPack(file.toFile(), "1.21.4"));
        String first = provider.getPackURL();
        assertTrue(provider.uploadPack(file.toFile(), "1.21.4"));
        assertEquals(first, provider.getPackURL());
        assertTrue(provider.uploadPack(file.toFile(), "1.21.5"));
        assertNotEquals(first, provider.getPackURL());
        Files.writeString(file, "changed content");
        assertTrue(provider.uploadPack(file.toFile(), "1.21.4"));
        assertNotEquals(first, provider.getPackURL());
    }

    @Test
    void privateBucketReturnsPresignedGetUrlAtConfiguredEndpoint() throws IOException {
        config.set("public-url", "");
        config.set("prefix", "");
        config.set("presigned-url-expiry", 3600);
        S3 provider = new S3(config);
        assertTrue(provider.uploadPack(pack("pack.zip", "private pack").toFile(), "1.21.4"));
        URI url = URI.create(provider.getPackURL());
        assertEquals("127.0.0.1", url.getHost());
        assertEquals(server.getAddress().getPort(), url.getPort());
        assertEquals("/packs/pack-1.21.4-" + provider.getOriginalSHA1() + ".zip", url.getPath());
        String query = URLDecoder.decode(url.getRawQuery(), StandardCharsets.UTF_8);
        assertTrue(query.contains("X-Amz-Algorithm=AWS4-HMAC-SHA256"));
        assertTrue(query.contains("X-Amz-Expires=3600"));
        assertTrue(query.contains("X-Amz-Signature="));
        assertFalse(provider.getPackURL().contains("test-secret"));
    }

    @Test
    void privateBucketRenewsSignedUrlsBeforeExpiryWithoutUploadingAgain() throws Exception {
        config.set("public-url", "");
        config.set("presigned-url-expiry", 3600);
        TestClock clock = new TestClock();
        S3 provider = new S3(config, clock);
        assertTrue(provider.uploadPack(pack("old.zip", "old pack").toFile(), "1.21.4"));
        String hash = provider.getOriginalSHA1();
        UUID uuid = provider.getPackUUID();
        String signed = provider.getPackURL();
        // Multi-version packs keep the link of their own upload while the shared provider uploads others.
        PackVersion packVersion = new PackVersion("1.21.4", 46, 46, 46, tempDir.resolve("old.zip").toFile());
        packVersion.setPackURLSource(provider.getPackURLSource());
        assertTrue(provider.uploadPack(pack("new.zip", "new pack").toFile(), "1.21.5"));
        assertEquals(2, uploads.size());

        clock.advance(Duration.ofMinutes(29));
        assertEquals(signed, packVersion.getPackURL());

        waitForNextSigningSecond();
        clock.advance(Duration.ofMinutes(1));
        String renewed = packVersion.getPackURL();
        assertNotEquals(signed, renewed);
        assertEquals(URI.create(signed).getPath(), URI.create(renewed).getPath());
        assertTrue(URLDecoder.decode(URI.create(renewed).getRawQuery(), StandardCharsets.UTF_8).contains("X-Amz-Expires=3600"));
        assertEquals(renewed, packVersion.getPackURL());
        assertTrue(provider.getPackURL().contains("pack-1.21.5-"));
        assertEquals(2, uploads.size());

        assertTrue(provider.uploadPack(pack("old-again.zip", "old pack").toFile(), "1.21.4"));
        assertEquals(hash, provider.getOriginalSHA1());
        assertEquals(uuid, provider.getPackUUID());
    }

    @Test
    void publicUrlDoesNotChangeOverTime() throws IOException {
        TestClock clock = new TestClock();
        S3 provider = new S3(config, clock);
        assertTrue(provider.uploadPack(pack("pack.zip", "public pack").toFile()));
        String url = provider.getPackURL();
        Supplier<String> source = provider.getPackURLSource();
        clock.advance(Duration.ofDays(30));
        assertEquals(url, provider.getPackURL());
        assertEquals(url, source.get());
        assertEquals(1, uploads.size());
    }

    @Test
    void rejectedUploadPreservesLastSuccessfulState() throws IOException {
        S3 provider = new S3(config);
        assertTrue(provider.uploadPack(pack("old.zip", "old content").toFile()));
        String url = provider.getPackURL();
        String hash = provider.getOriginalSHA1();
        UUID uuid = provider.getPackUUID();
        status = 403;
        assertFalse(provider.uploadPack(pack("new.zip", "new content").toFile()));
        assertEquals(url, provider.getPackURL());
        assertEquals(hash, provider.getOriginalSHA1());
        assertEquals(uuid, provider.getPackUUID());
        logs.verify(() -> Logs.logError("S3 resource pack upload failed (HTTP <blue>403</blue>)."));
    }

    @Test
    void invalidConfigurationFailsBeforeSendingOrPublishing() throws IOException {
        Path file = pack("pack.zip", "pack");
        config.set("secret-key", "");
        S3 provider = new S3(config);
        assertFalse(provider.uploadPack(file.toFile()));
        assertNull(provider.getPackURL());
        assertNull(provider.getSHA1());
        config.set("secret-key", "test-secret");
        config.set("endpoint", "https://test-access:test-secret@example.com");
        assertFalse(new S3(config).uploadPack(file.toFile()));
        config.set("endpoint", "http://127.0.0.1:" + server.getAddress().getPort());
        config.set("public-url", "https://cdn.example.com?token=test-secret");
        assertFalse(new S3(config).uploadPack(file.toFile()));
        config.set("public-url", "");
        for (long expiry : new long[]{0, -1, 604801}) {
            config.set("presigned-url-expiry", expiry);
            assertFalse(new S3(config).uploadPack(file.toFile()));
        }
        assertTrue(uploads.isEmpty());
    }

    @Test
    void missingFileDoesNotSendRequest() {
        assertFalse(new S3(config).uploadPack(tempDir.resolve("missing.zip").toFile()));
        assertTrue(uploads.isEmpty());
    }

    private Path pack(String name, String contents) throws IOException {
        return Files.writeString(tempDir.resolve(name), contents);
    }

    /** The SDK signs with the wall clock, which has a resolution of one second. */
    private static void waitForNextSigningSecond() throws InterruptedException {
        long second = Instant.now().getEpochSecond();
        while (Instant.now().getEpochSecond() == second) Thread.sleep(10);
    }

    private static final class TestClock extends Clock {
        private Instant now = Instant.now();

        void advance(Duration duration) { now = now.plus(duration); }
        @Override public Instant instant() { return now; }
        @Override public ZoneId getZone() { return ZoneOffset.UTC; }
        @Override public Clock withZone(ZoneId zone) { return this; }
    }

    private record Upload(String method, URI uri, byte[] body, String authorization, String contentType) {}
}
