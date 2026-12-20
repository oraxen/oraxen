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
import java.nio.file.attribute.PosixFilePermissions;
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
        Logs.logWarning("The pack.output.compression value <blue>" + configured + "</blue> is invalid. Oraxen will use BEST_COMPRESSION. The valid values are <blue>"
                + String.join(", ", COMPRESSION_LEVELS.keySet()) + "</blue>.");
        return Deflater.BEST_COMPRESSION;
    }

    /**
     * Builds the ZIP next to {@code outputFile} and replaces it only after the build succeeds.
     *
     * @return false if the build failed and the previous ZIP was kept
     */
    public static boolean writeZipFile(final File outputFile,
            final List<VirtualFile> fileList) {
        try {
            writeZip(outputFile.toPath(), fileList, compressionLevel(), Settings.COMMENT.toString(),
                    Settings.PACK_SIZE_SPOOFING.toBool(), Boolean.TRUE.equals(Settings.PACK_REPLACEMENT.getValue()));
            return true;
        } catch (final IOException | RuntimeException ex) {
            Logs.logError("Failed to write resource pack zip " + outputFile.getName() + ", keeping the previous one");
            Logs.debug(ex);
            return false;
        }
    }

    static void writeZip(Path target, List<VirtualFile> files, int compressionLevel, String comment,
            boolean spoofSize, boolean replaceStrings) throws IOException {
        target = target.toAbsolutePath();
        Files.createDirectories(target.getParent());
        // Root-level ZIPs are not collected as pack sources, so a leftover temporary file is ignored.
        Path temporary = createTemporary(target.getParent());
        int written = 0;
        try {
            try (OutputStream output = Files.newOutputStream(temporary);
                ZipOutputStream zos = new ZipOutputStream(output, StandardCharsets.UTF_8)) {
                zos.setLevel(compressionLevel);
                zos.setComment(comment);
                for (; written < files.size(); written++) {
                    VirtualFile file = files.get(written);
                    addToZip(file.getPath(), file.getInputStream(), zos, replaceStrings);
                }
            }
            if (spoofSize) ZipSizeSpoofer.spoof(temporary);
            replace(temporary, target);
        } finally {
            for (int i = written + 1; i < files.size(); i++) files.get(i).closeUnreadInput();
            try {
                Files.deleteIfExists(temporary);
            } catch (IOException ignored) {
            }
        }
    }

    private static Path createTemporary(Path directory) throws IOException {
        if (!directory.getFileSystem().supportedFileAttributeViews().contains("posix"))
            return Files.createTempFile(directory, ".oraxen-pack-", ".zip");
        return Files.createTempFile(directory, ".oraxen-pack-", ".zip",
                PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rw-r--r--")));
    }

    private static void replace(Path source, Path target) throws IOException {
        try {
            Files.move(source, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (AtomicMoveNotSupportedException exception) {
            Files.move(source, target, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    public static void addToZip(String zipFilePath, final InputStream fis, ZipOutputStream zos) throws IOException {
        addToZip(zipFilePath, fis, zos, false);
    }

    private static void addToZip(String zipFilePath, InputStream fis, ZipOutputStream zos,
            boolean replaceStrings) throws IOException {
        final ZipEntry zipEntry = new ZipEntry(zipFilePath);
        zipEntry.setLastModifiedTime(FileTime.fromMillis(0L));
        if (!DuplicationHandler.tryOpenEntry(zos, zipEntry)) {
            if (fis != null) fis.close();
            return;
        }

        if (fis == null) throw new IOException("Failed to open zip entry " + zipFilePath);

        try (InputStream in = fis) {
            if (replaceStrings && (zipFilePath.endsWith(".json") || zipFilePath.endsWith(".mcmeta"))) {
                JsonStringReplacement.write(in, zos);
            } else {
                in.transferTo(zos);
            }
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
