package io.th0rgal.oraxen.pack.dispatch;

import io.th0rgal.oraxen.utils.logs.Logs;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.Mockito.mockStatic;

class SendablePackTest {

    private static final byte[] SHA1 = new byte[20];
    private static final String URL = "https://atlas.oraxen.com/pack.zip?id=abc";

    private MockedStatic<Logs> logs;

    @BeforeEach
    void mockLogs() {
        logs = mockStatic(Logs.class);
    }

    @AfterEach
    void closeLogs() {
        logs.close();
    }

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
    void rejectsMissingUploadData() {
        assertNull(SendablePack.of(null, null, SHA1, "test"));
        assertNull(SendablePack.of(null, URL, null, "test"));
    }

    @Test
    void rejectsInvalidHash() {
        assertNull(SendablePack.of(null, URL, new byte[19], "test"));
    }

    @Test
    void rejectsInvalidUrl() {
        assertNull(SendablePack.of(null, "not a url", SHA1, "test"));
        assertNull(SendablePack.of(null, "/pack.zip", SHA1, "test"));
        assertNull(SendablePack.of(null, "ftp://example.com/pack.zip", SHA1, "test"));
    }
}
