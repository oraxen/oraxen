package io.th0rgal.oraxen.pack.dispatch;

import io.th0rgal.oraxen.utils.HashUtils;
import io.th0rgal.oraxen.utils.logs.Logs;
import org.jetbrains.annotations.Nullable;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.UUID;

/** An uploaded pack with a valid download URL, SHA-1 hash and pack id. */
record SendablePack(UUID id, URI uri, byte[] sha1) {

    private static final int SHA1_LENGTH = 20;

    String hash() {
        return HashUtils.bytesToHex(sha1);
    }

    /**
     * Validates upload data before it is sent to a client.
     * A missing pack id falls back to the id derived from the hash.
     *
     * @return The pack, or null when the URL or hash is missing or invalid
     */
    @Nullable
    static SendablePack of(@Nullable UUID id, @Nullable String url, @Nullable byte[] sha1, String target) {
        String problem = findProblem(url, sha1);
        if (problem != null) {
            Logs.logError("The resource pack cannot be sent to <blue>" + target + "</blue> because <blue>" + problem + "</blue>.");
            return null;
        }
        return new SendablePack(id != null ? id : UUID.nameUUIDFromBytes(sha1), parseUri(url), sha1);
    }

    /** Returns why the upload data cannot be sent, or null when it is valid. URLs must be absolute http(s) URLs. */
    @Nullable
    static String findProblem(@Nullable String url, @Nullable byte[] sha1) {
        if (url == null || sha1 == null) return "pack is not fully uploaded (missing url/sha1)";
        if (sha1.length != SHA1_LENGTH) return "invalid SHA-1 hash " + HashUtils.bytesToHex(sha1);
        if (parseUri(url) == null) return "invalid URL " + url;
        return null;
    }

    @Nullable
    private static URI parseUri(String url) {
        try {
            URI uri = new URI(url.trim());
            String scheme = uri.getScheme();
            boolean web = "http".equalsIgnoreCase(scheme) || "https".equalsIgnoreCase(scheme);
            return web && uri.getHost() != null ? uri : null;
        } catch (URISyntaxException exception) {
            return null;
        }
    }
}
