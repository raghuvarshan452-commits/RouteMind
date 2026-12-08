package com.routemind.importer.validator;

import com.routemind.importer.GTFSCSVReader;
import org.apache.commons.csv.CSVRecord;

import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Validates raw GTFS {@code trips.txt} records before persistence.
 */
public class TripValidator {

    /**
     * Validates a trip CSV record against feed-scoped route references, service IDs,
     * and feed-local trip ID uniqueness.
     *
     * @param record        CSV row from {@code trips.txt}
     * @param routeLookup   imported {@code gtfs_route_id -> route_pk} for this feed
     * @param validServices known {@code gtfs_service_id}s from calendar/calendar_dates
     * @param seenTripIds   trip IDs already seen in this feed
     * @return empty if valid, or a descriptive validation error message
     */
    public Optional<String> validate(CSVRecord record,
                                     Map<String, Long> routeLookup,
                                     Set<String> validServices,
                                     Set<String> seenTripIds) {
        String tripId = GTFSCSVReader.getOptional(record, "trip_id");
        if (tripId == null) {
            return Optional.of("Missing trip_id at line " + record.getRecordNumber());
        }

        if (seenTripIds.contains(tripId)) {
            return Optional.of("DUPLICATE: Duplicate trip_id='" + tripId + "' within feed");
        }

        String routeId = GTFSCSVReader.getOptional(record, "route_id");
        if (routeId == null || !routeLookup.containsKey(routeId)) {
            return Optional.of("Invalid or unknown route_id='" + routeId + "' for trip_id=" + tripId);
        }

        String serviceId = GTFSCSVReader.getOptional(record, "service_id");
        if (serviceId == null) {
            return Optional.of("Missing service_id for trip_id=" + tripId);
        }
        if (!validServices.isEmpty() && !validServices.contains(serviceId)) {
            return Optional.of("Unknown service_id='" + serviceId + "' for trip_id=" + tripId);
        }

        return Optional.empty();
    }
}
