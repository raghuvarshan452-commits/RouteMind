package com.routemind.importer.validator;

import com.routemind.importer.GTFSCSVReader;
import org.apache.commons.csv.CSVRecord;

import java.util.Optional;

/**
 * Validates raw GTFS {@code stops.txt} records before persistence.
 */
public class StopValidator {

    /**
     * Validates a stop CSV record.
     *
     * @param record CSV row from {@code stops.txt}
     * @return empty if valid, or a descriptive validation error message
     */
    public Optional<String> validate(CSVRecord record) {
        String stopId = GTFSCSVReader.getOptional(record, "stop_id");
        if (stopId == null) {
            return Optional.of("Missing stop_id at line " + record.getRecordNumber());
        }

        int locationType = 0;
        String locRaw = GTFSCSVReader.getOptional(record, "location_type");
        if (locRaw != null) {
            try {
                locationType = Integer.parseInt(locRaw);
                if (locationType < 0 || locationType > 4) {
                    return Optional.of("Invalid location_type '" + locRaw + "' for stop_id=" + stopId);
                }
            } catch (NumberFormatException ex) {
                return Optional.of("Non-numeric location_type '" + locRaw + "' for stop_id=" + stopId);
            }
        }

        // GTFS requires non-empty stop_name for location_type 0, 1, 2
        String stopName = GTFSCSVReader.getOptional(record, "stop_name");
        if (locationType <= 2 && stopName == null) {
            return Optional.of("Missing stop_name for stop_id=" + stopId);
        }

        String latRaw = GTFSCSVReader.getOptional(record, "stop_lat");
        String lonRaw = GTFSCSVReader.getOptional(record, "stop_lon");
        if (latRaw == null || lonRaw == null) {
            return Optional.of("Missing coordinates for stop_id=" + stopId);
        }

        try {
            double lat = Double.parseDouble(latRaw);
            double lon = Double.parseDouble(lonRaw);
            if (Double.isNaN(lat) || Double.isNaN(lon) || lat < -90.0 || lat > 90.0 || lon < -180.0 || lon > 180.0) {
                return Optional.of("Out-of-range coordinates (" + lat + ", " + lon + ") for stop_id=" + stopId);
            }
        } catch (NumberFormatException ex) {
            return Optional.of("Non-numeric coordinates (" + latRaw + ", " + lonRaw + ") for stop_id=" + stopId);
        }

        return Optional.empty();
    }
}
