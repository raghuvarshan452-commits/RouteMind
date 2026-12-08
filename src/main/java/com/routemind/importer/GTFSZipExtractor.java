package com.routemind.importer;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipException;
import java.util.zip.ZipFile;

/**
 * Safely extracts GTFS ZIP archives into feed-specific directories while
 * preserving original ZIP files untouched and preventing ZIP path-traversal
 * (Zip Slip) attacks.
 */
public class GTFSZipExtractor {

    private static final Logger LOGGER = LoggerFactory.getLogger(GTFSZipExtractor.class);
    private static final int BUFFER_SIZE = 8192;

    public static final Set<String> REQUIRED_GTFS_FILES = Set.of(
            "agency.txt",
            "stops.txt",
            "routes.txt",
            "trips.txt",
            "stop_times.txt"
    );

    /**
     * Extracts {@code zipPath} safely into {@code destinationDir} without modifying
     * the original archive or touching sibling feed directories.
     *
     * @param zipPath        path to source GTFS ZIP archive in {@code datasets/incoming/}
     * @param destinationDir feed-specific target directory (e.g., {@code datasets/extracted/mtc})
     * @return extraction summary containing extracted file names and missing required files
     * @throws IOException if the archive is invalid, unreadable, or contains a path-traversal entry
     */
    public ExtractionResult extract(Path zipPath, Path destinationDir) throws IOException {
        Objects.requireNonNull(zipPath, "zipPath must not be null");
        Objects.requireNonNull(destinationDir, "destinationDir must not be null");

        if (!Files.isRegularFile(zipPath)) {
            throw new IOException("GTFS ZIP archive not found: " + zipPath);
        }

        Path normalizedDest = destinationDir.toAbsolutePath().normalize();
        Files.createDirectories(normalizedDest);

        List<String> extractedFiles = new ArrayList<>();

        try (ZipFile zipFile = new ZipFile(zipPath.toFile())) {
            var entries = zipFile.entries();
            if (!entries.hasMoreElements()) {
                throw new IOException("GTFS ZIP archive is empty: " + zipPath);
            }

            while (entries.hasMoreElements()) {
                ZipEntry entry = entries.nextElement();
                String entryName = entry.getName();

                // Normalize target path and enforce Zip Slip protection
                Path targetPath = normalizedDest.resolve(entryName).normalize();
                if (!targetPath.startsWith(normalizedDest)) {
                    throw new IOException("Blocked ZIP path traversal attempt: " + entryName);
                }

                if (entry.isDirectory()) {
                    Files.createDirectories(targetPath);
                    continue;
                }

                if (targetPath.getParent() != null) {
                    Files.createDirectories(targetPath.getParent());
                }

                try (InputStream in = zipFile.getInputStream(entry);
                     OutputStream out = Files.newOutputStream(targetPath)) {
                    byte[] buffer = new byte[BUFFER_SIZE];
                    int read;
                    while ((read = in.read(buffer)) != -1) {
                        out.write(buffer, 0, read);
                    }
                }

                extractedFiles.add(targetPath.getFileName().toString());
            }
        } catch (ZipException ex) {
            throw new IOException("Invalid or corrupted GTFS ZIP archive: " + zipPath, ex);
        }

        List<String> missingRequired = new ArrayList<>();
        for (String required : REQUIRED_GTFS_FILES) {
            if (!Files.isRegularFile(normalizedDest.resolve(required))) {
                missingRequired.add(required);
            }
        }

        LOGGER.info("Extracted {} files from {} into {} (missing required: {})",
                extractedFiles.size(), zipPath.getFileName(), normalizedDest, missingRequired.size());

        return new ExtractionResult(normalizedDest, extractedFiles, missingRequired);
    }

    public static final class ExtractionResult {
        private final Path extractedDir;
        private final List<String> extractedFiles;
        private final List<String> missingRequiredFiles;

        public ExtractionResult(Path extractedDir, List<String> extractedFiles, List<String> missingRequiredFiles) {
            this.extractedDir = extractedDir;
            this.extractedFiles = Collections.unmodifiableList(new ArrayList<>(extractedFiles));
            this.missingRequiredFiles = Collections.unmodifiableList(new ArrayList<>(missingRequiredFiles));
        }

        public Path getExtractedDir() {
            return extractedDir;
        }

        public List<String> getExtractedFiles() {
            return extractedFiles;
        }

        public List<String> getMissingRequiredFiles() {
            return missingRequiredFiles;
        }

        public boolean hasAllRequiredFiles() {
            return missingRequiredFiles.isEmpty();
        }
    }
}
