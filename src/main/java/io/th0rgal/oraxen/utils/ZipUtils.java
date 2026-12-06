package io.th0rgal.oraxen.utils;

import io.th0rgal.oraxen.configs.Settings;
import io.th0rgal.oraxen.pack.generation.DuplicationHandler;
import io.th0rgal.oraxen.utils.logs.Logs;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.FileTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.zip.Deflater;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

public class ZipUtils {

    private static final Map<String, Integer> COMPRESSION_LEVELS = new LinkedHashMap<>();

    static {
        COMPRESSION_LEVELS.put("NO_COMPRESSION", Deflater.NO_COMPRESSION);
        COMPRESSION_LEVELS.put("BEST_SPEED", Deflater.BEST_SPEED);
        COMPRESSION_LEVELS.put("DEFAULT_COMPRESSION", Deflater.DEFAULT_COMPRESSION);
        COMPRESSION_LEVELS.put("BEST_COMPRESSION", Deflater.BEST_COMPRESSION);
    }

    private ZipUtils() {
    }

    private static int compressionLevel() {
        String configured = String.valueOf(Settings.COMPRESSION.getValue());
        Integer level = COMPRESSION_LEVELS.get(configured.toUpperCase(Locale.ROOT));
        if (level != null) return level;
        Logs.logWarning("Invalid pack.compression value " + configured + ", using BEST_COMPRESSION. Valid values are "
                + String.join(", ", COMPRESSION_LEVELS.keySet()));
        return Deflater.BEST_COMPRESSION;
    }

    /**
     * Builds the ZIP next to {@code outputFile} and replaces it only after the build succeeds.
     *
     * @return false if the build failed and the previous ZIP was kept
     */
    public static boolean writeZipFile(final File outputFile,
            final List<VirtualFile> fileList) {

        final int compressionLevel = compressionLevel();
        Path target = outputFile.toPath().toAbsolutePath();
        Path temporary = null;
        try {
            Files.createDirectories(target.getParent());
            // Root-level ZIPs are not collected as pack sources, so a leftover temporary file is ignored.
            temporary = Files.createTempFile(target.getParent(), ".oraxen-pack-", ".zip");
            try (final OutputStream fos = Files.newOutputStream(temporary);
                final ZipOutputStream zos = new ZipOutputStream(fos, StandardCharsets.UTF_8)) {
                zos.setLevel(compressionLevel);
                zos.setComment(Settings.COMMENT.toString());
                for (final VirtualFile file : fileList) {
                    addToZip(file.getPath(), file.getInputStream(), zos);
                }
            }
            if (Settings.PACK_SIZE_SPOOFING.toBool()) ZipSizeSpoofer.spoof(temporary);
            replace(temporary, target);
            return true;
        } catch (final IOException | RuntimeException ex) {
            Logs.logError("Failed to write resource pack zip " + outputFile.getName() + ", keeping the previous one");
            Logs.debug(ex);
            return false;
        } finally {
            if (temporary != null) {
                try {
                    Files.deleteIfExists(temporary);
                } catch (IOException ignored) {
                }
            }
        }
    }

    private static void replace(Path source, Path target) throws IOException {
        try {
            Files.move(source, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (AtomicMoveNotSupportedException exception) {
            Files.move(source, target, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    public static void addToZip(String zipFilePath, final InputStream fis, ZipOutputStream zos) throws IOException {
        final ZipEntry zipEntry = new ZipEntry(zipFilePath);
        zipEntry.setLastModifiedTime(FileTime.fromMillis(0L));
        if (!DuplicationHandler.tryOpenEntry(zos, zipEntry)) {
            if (fis != null) fis.close();
            return;
        }

        if (fis == null) {
            Logs.logWarning("Skipping zip entry with null input stream: " + zipFilePath);
            try {
                zos.closeEntry();
            } catch (IOException ignored) {
            }
            return;
        }

        try (InputStream in = fis) {
            in.transferTo(zos);
        } catch (IOException exception) {
            throw new IOException("Failed to write zip entry " + zipFilePath, exception);
        } finally {
            try {
                zos.closeEntry();
            } catch (IOException ignored) {
            }
        }
    }
}
