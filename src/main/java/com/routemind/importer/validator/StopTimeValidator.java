package com.routemind.importer.validator;

import com.routemind.importer.GTFSCSVReader;
import com.routemind.utils.GtfsTimeUtils;
import org.apache.commons.csv.CSVRecord;

import java.util.Map;
import java.util.Optional;

/**
 * Validates raw GTFS {@code stop_times.txt} records, including extended GTFS
 * timestamps exceeding {@code 24:00:00} (such as {@code 25:15:00}).
 */
public class StopTimeValidator {

    /**
     * Validates a single stop_time CSV record in streaming mode.
     *
     * @param record     CSV row from {@code stop_times.txt}
     * @param tripLookup imported {@code gtfs_trip_id -> trip_pk} map
     * @param stopLookup imported {@code gtfs_stop_id -> stop_pk} map
     * @return empty if valid, or a descriptive validation error message
     */
    public Optional<String> validate(CSVRecord record,
                                     Map<String, Long> tripLookup,
                                     Map<String, Long> stopLookup) {
        String tripId = GTFSCSVReader.getOptional(record, "trip_id");
        if (tripId == null || !tripLookup.containsKey(tripId)) {
            return Optional.of("Unknown trip_id='" + tripId + "' at line " + record.getRecordNumber());
        }

        String stopId = GTFSCSVReader.getOptional(record, "stop_id");
        if (stopId == null || !stopLookup.containsKey(stopId)) {
            return Optional.of("Unknown stop_id='" + stopId + "' for trip_id=" + tripId);
        }

        String seqRaw = GTFSCSVReader.getOptional(record, "stop_sequence");
        if (seqRaw == null) {
            return Optional.of("Missing stop_sequence for trip_id=" + tripId);
        }
        try {
            int seq = Integer.parseInt(seqRaw);
            if (seq < 0) {
                return Optional.of("Negative stop_sequence=" + seq + " for trip_id=" + tripId);
            }
        } catch (NumberFormatException ex) {
            return Optional.of("Non-numeric stop_sequence='" + seqRaw + "' for trip_id=" + tripId);
        }

        String arrRaw = GTFSCSVReader.getOptional(record, "arrival_time");
        String depRaw = GTFSCSVReader.getOptional(record, "departure_time");
        if (arrRaw == null || depRaw == null) {
            return Optional.of("Missing arrival_time or departure_time for trip_id=" + tripId + ", seq=" + seqRaw);
        }

        try {
            long arrSecs = GtfsTimeUtils.toSeconds(arrRaw);
            long depSecs = GtfsTimeUtils.toSeconds(depRaw);
            if (depSecs < arrSecs) {
                return Optional.of("departure_time (" + depRaw + ") precedes arrival_time (" + arrRaw
                        + ") for trip_id=" + tripId + ", seq=" + seqRaw);
            }
        } catch (IllegalArgumentException ex) {
            return Optional.of("Invalid GTFS time for trip_id=" + tripId + ": " + ex.getMessage());
        }

        return Optional.empty();
    }
}
