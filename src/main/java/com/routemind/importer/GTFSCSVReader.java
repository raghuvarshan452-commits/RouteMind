package com.routemind.importer;

import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVParser;
import org.apache.commons.csv.CSVRecord;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.PushbackInputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Iterator;
import java.util.Map;
import java.util.Objects;

/**
 * Streaming UTF-8 GTFS CSV reader built on Apache Commons CSV.
 *
 * <p>Strips optional UTF-8 BOMs, reads headers dynamically, supports quoted fields
 * and empty optional columns, and streams records one by one so large files
 * (e.g., 67 MB MTC {@code stop_times.txt}) are never loaded into memory.</p>
 */
public class GTFSCSVReader implements Iterable<CSVRecord>, AutoCloseable {

    private final BufferedReader reader;
    private final CSVParser parser;

    public GTFSCSVReader(Path csvPath) throws IOException {
        Objects.requireNonNull(csvPath, "csvPath must not be null");
        PushbackInputStream pbis = new PushbackInputStream(Files.newInputStream(csvPath), 3);
        stripUtf8Bom(pbis);

        this.reader = new BufferedReader(new InputStreamReader(pbis, StandardCharsets.UTF_8), 65536);
        CSVFormat format = CSVFormat.DEFAULT.builder()
                .setHeader()
                .setSkipHeaderRecord(true)
                .setIgnoreSurroundingSpaces(true)
                .setIgnoreEmptyLines(true)
                .setTrim(true)
                .setAllowMissingColumnNames(true)
                .build();
        this.parser = format.parse(this.reader);
    }

    public Map<String, Integer> getHeaderMap() {
        return parser.getHeaderMap();
    }

    public boolean hasColumn(String columnName) {
        return parser.getHeaderMap() != null && parser.getHeaderMap().containsKey(columnName);
    }

    /**
     * Safely retrieves an optional column value, returning {@code null} if the
     * column does not exist in the CSV header or the cell is blank.
     */
    public static String getOptional(CSVRecord record, String columnName) {
        if (record == null || !record.isMapped(columnName)) {
            return null;
        }
        String value = record.get(columnName);
        return (value == null || value.isBlank()) ? null : value.trim();
    }

    /**
     * Safely retrieves a required column value (trimmed), returning {@code ""} if absent.
     */
    public static String getRequired(CSVRecord record, String columnName) {
        String val = getOptional(record, columnName);
        return (val == null) ? "" : val;
    }

    @Override
    public Iterator<CSVRecord> iterator() {
        return parser.iterator();
    }

    @Override
    public void close() throws IOException {
        try (BufferedReader r = reader; CSVParser p = parser) {
            // Both closed cleanly via try-with-resources.
        }
    }

    private static void stripUtf8Bom(PushbackInputStream pbis) throws IOException {
        byte[] bom = new byte[3];
        int n = pbis.read(bom, 0, 3);
        if (n == 3 && (bom[0] & 0xFF) == 0xEF && (bom[1] & 0xFF) == 0xBB && (bom[2] & 0xFF) == 0xBF) {
            return;
        }
        if (n > 0) {
            pbis.unread(bom, 0, n);
        }
    }
}
