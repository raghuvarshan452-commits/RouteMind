package com.routemind.importer.validator;

import com.routemind.importer.GTFSCSVReader;
import org.apache.commons.csv.CSVRecord;

import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Validates raw GTFS {@code routes.txt} records before persistence.
 */
public class RouteValidator {

    /** Standard GTFS route_type codes (0..7, 11, 12). */
    private static final Set<Integer> VALID_ROUTE_TYPES = Set.of(0, 1, 2, 3, 4, 5, 6, 7, 11, 12);

    /**
     * Validates a route CSV record against feed-scoped agency references and GTFS route types.
     *
     * @param record       CSV row from {@code routes.txt}
     * @param agencyLookup map of imported {@code gtfs_agency_id -> agency_pk} for this feed
     * @return empty if valid, or a descriptive validation error message
     */
    public Optional<String> validate(CSVRecord record, Map<String, Long> agencyLookup) {
        String routeId = GTFSCSVReader.getOptional(record, "route_id");
        if (routeId == null) {
            return Optional.of("Missing route_id at line " + record.getRecordNumber());
        }

        String shortName = GTFSCSVReader.getOptional(record, "route_short_name");
        String longName = GTFSCSVReader.getOptional(record, "route_long_name");
        if (shortName == null && longName == null) {
            return Optional.of("Both route_short_name and route_long_name are empty for route_id=" + routeId);
        }

        String routeTypeRaw = GTFSCSVReader.getOptional(record, "route_type");
        if (routeTypeRaw == null) {
            return Optional.of("Missing route_type for route_id=" + routeId);
        }
        try {
            int routeType = Integer.parseInt(routeTypeRaw);
            if (!VALID_ROUTE_TYPES.contains(routeType)) {
                return Optional.of("Invalid GTFS route_type=" + routeType + " for route_id=" + routeId);
            }
        } catch (NumberFormatException ex) {
            return Optional.of("Non-numeric route_type='" + routeTypeRaw + "' for route_id=" + routeId);
        }

        String agencyId = GTFSCSVReader.getOptional(record, "agency_id");
        if (agencyId != null && !agencyLookup.containsKey(agencyId)) {
            return Optional.of("Unknown agency_id='" + agencyId + "' for route_id=" + routeId);
        }
        if (agencyId == null && agencyLookup.isEmpty()) {
            return Optional.of("No agency available in feed for route_id=" + routeId);
        }

        return Optional.empty();
    }
}
