package com.routemind.importer;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Validates extracted GTFS directory contents: checks required files,
 * required CSV column headers, optional GTFS files, and detects GTFS Fares v2
 * files ({@code fare_products.txt}, {@code fare_leg_rules.txt}, {@code fare_transfer_rules.txt}).
 */
public class GTFSFileValidator {

    private static final Map<String, Set<String>> REQUIRED_FILE_COLUMNS = new LinkedHashMap<>();

    static {
        REQUIRED_FILE_COLUMNS.put("agency.txt", Set.of("agency_name", "agency_url", "agency_timezone"));
        REQUIRED_FILE_COLUMNS.put("stops.txt", Set.of("stop_id", "stop_name", "stop_lat", "stop_lon"));
        REQUIRED_FILE_COLUMNS.put("routes.txt", Set.of("route_id", "route_type"));
        REQUIRED_FILE_COLUMNS.put("trips.txt", Set.of("route_id", "service_id", "trip_id"));
        REQUIRED_FILE_COLUMNS.put("stop_times.txt", Set.of("trip_id", "arrival_time", "departure_time", "stop_id", "stop_sequence"));
    }

    private static final List<String> OPTIONAL_GTFS_FILES = List.of(
            "calendar.txt",
            "calendar_dates.txt",
            "transfers.txt",
            "shapes.txt",
            "fare_attributes.txt",
            "fare_rules.txt",
            "frequencies.txt",
            "feed_info.txt"
    );

    private static final List<String> FARES_V2_FILES = List.of(
            "fare_products.txt",
            "fare_leg_rules.txt",
            "fare_transfer_rules.txt"
    );

    /**
     * Validates an extracted GTFS feed directory.
     *
     * @param extractedDir directory containing extracted {@code *.txt} files
     * @return structured {@link ValidationResult}
     * @throws IOException if a CSV header cannot be read
     */
    public ValidationResult validate(Path extractedDir) throws IOException {
        List<String> errors = new ArrayList<>();
        List<String> warnings = new ArrayList<>();
        List<String> presentOptionalFiles = new ArrayList<>();
        List<String> presentFaresV2Files = new ArrayList<>();

        for (Map.Entry<String, Set<String>> entry : REQUIRED_FILE_COLUMNS.entrySet()) {
            String fileName = entry.getKey();
            Path filePath = extractedDir.resolve(fileName);
            if (!Files.isRegularFile(filePath)) {
                errors.add("Missing required GTFS file: " + fileName);
                continue;
            }
            try (GTFSCSVReader reader = new GTFSCSVReader(filePath)) {
                for (String requiredCol : entry.getValue()) {
                    if (!reader.hasColumn(requiredCol)) {
                        errors.add("Missing required column '" + requiredCol + "' in " + fileName);
                    }
                }
            }
        }

        boolean hasCalendar = Files.isRegularFile(extractedDir.resolve("calendar.txt"));
        boolean hasCalendarDates = Files.isRegularFile(extractedDir.resolve("calendar_dates.txt"));
        if (!hasCalendar && !hasCalendarDates) {
            errors.add("At least one of calendar.txt or calendar_dates.txt must be present.");
        }

        for (String opt : OPTIONAL_GTFS_FILES) {
            if (Files.isRegularFile(extractedDir.resolve(opt))) {
                presentOptionalFiles.add(opt);
            }
        }

        for (String v2 : FARES_V2_FILES) {
            if (Files.isRegularFile(extractedDir.resolve(v2))) {
                presentFaresV2Files.add(v2);
                warnings.add("Detected GTFS Fares v2 file '" + v2
                        + "' (v2 fare schema not supported in Stage 2/3; logged for future extension).");
            }
        }

        return new ValidationResult(errors.isEmpty(), errors, warnings, presentOptionalFiles, presentFaresV2Files);
    }

    public static final class ValidationResult {
        private final boolean valid;
        private final List<String> errors;
        private final List<String> warnings;
        private final List<String> optionalFilesPresent;
        private final List<String> faresV2FilesPresent;

        public ValidationResult(boolean valid, List<String> errors, List<String> warnings,
                                List<String> optionalFilesPresent, List<String> faresV2FilesPresent) {
            this.valid = valid;
            this.errors = Collections.unmodifiableList(new ArrayList<>(errors));
            this.warnings = Collections.unmodifiableList(new ArrayList<>(warnings));
            this.optionalFilesPresent = Collections.unmodifiableList(new ArrayList<>(optionalFilesPresent));
            this.faresV2FilesPresent = Collections.unmodifiableList(new ArrayList<>(faresV2FilesPresent));
        }

        public boolean isValid() {
            return valid;
        }

        public List<String> getErrors() {
            return errors;
        }

        public List<String> getWarnings() {
            return warnings;
        }

        public List<String> getOptionalFilesPresent() {
            return optionalFilesPresent;
        }

        public List<String> getFaresV2FilesPresent() {
            return faresV2FilesPresent;
        }
    }
}
