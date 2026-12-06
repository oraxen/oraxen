package io.th0rgal.oraxen.pack.dispatch;

import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

class SendablePackTest {

    private static final byte[] SHA1 = new byte[20];
    private static final String URL = "https://atlas.oraxen.com/pack.zip?id=abc";

    @Test
    void keepsUploadedPackId() {
        UUID id = UUID.randomUUID();
        SendablePack pack = SendablePack.of(id, URL, SHA1, "test");
        assertNotNull(pack);
        assertEquals(id, pack.id());
        assertEquals(URL, pack.uri().toString());
        assertEquals("0".repeat(40), pack.hash());
    }

    @Test
    void derivesMissingPackIdFromHash() {
        SendablePack pack = SendablePack.of(null, URL, SHA1, "test");
        assertNotNull(pack);
        assertEquals(UUID.nameUUIDFromBytes(SHA1), pack.id());
    }

    @Test
    void acceptsHttpUrls() {
        assertNull(SendablePack.findProblem(URL, SHA1));
        assertNull(SendablePack.findProblem("http://127.0.0.1:8082/pack.zip", SHA1));
    }

    @Test
    void rejectsMissingUploadData() {
        assertNotNull(SendablePack.findProblem(null, SHA1));
        assertNotNull(SendablePack.findProblem(URL, null));
    }

    @Test
    void rejectsInvalidHash() {
        assertNotNull(SendablePack.findProblem(URL, new byte[19]));
    }

    @Test
    void rejectsInvalidUrl() {
        assertNotNull(SendablePack.findProblem("not a url", SHA1));
        assertNotNull(SendablePack.findProblem("/pack.zip", SHA1));
        assertNotNull(SendablePack.findProblem("ftp://example.com/pack.zip", SHA1));
    }
}
