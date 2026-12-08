package com.routemind.importer;

import com.routemind.model.Agency;
import com.routemind.model.Route;
import com.routemind.model.Stop;
import com.routemind.model.StopTime;
import com.routemind.model.TransportMode;
import com.routemind.model.Trip;
import com.routemind.utils.GtfsTimeUtils;
import org.apache.commons.csv.CSVRecord;

/**
 * Maps raw Apache Commons CSV {@link CSVRecord} rows into strongly-typed
 * RouteMind domain objects, safely handling optional/empty fields and
 * extended GTFS timestamps.
 */
public final class GTFSRecordMapper {

    private GTFSRecordMapper() {
        // Static mapper utility.
    }

    public static Agency mapAgency(long feedId, CSVRecord rec) {
        String gtfsAgencyId = GTFSCSVReader.getOptional(rec, "agency_id");
        if (gtfsAgencyId == null) {
            gtfsAgencyId = "DEFAULT_AGENCY";
        }
        String name = GTFSCSVReader.getRequired(rec, "agency_name");
        String url = GTFSCSVReader.getOptional(rec, "agency_url");
        String timezone = GTFSCSVReader.getOptional(rec, "agency_timezone");
        if (timezone == null) {
            timezone = "Asia/Kolkata";
        }
        String lang = GTFSCSVReader.getOptional(rec, "agency_lang");
        return new Agency(feedId, gtfsAgencyId, name, url, timezone, lang);
    }

    public static Stop mapStop(long feedId, CSVRecord rec) {
        String stopId = GTFSCSVReader.getRequired(rec, "stop_id");
        String stopName = GTFSCSVReader.getRequired(rec, "stop_name");
        double lat = Double.parseDouble(GTFSCSVReader.getRequired(rec, "stop_lat"));
        double lon = Double.parseDouble(GTFSCSVReader.getRequired(rec, "stop_lon"));
        int locationType = parseIntOrDefault(GTFSCSVReader.getOptional(rec, "location_type"), 0);

        Stop stop = new Stop(feedId, stopId, stopName, lat, lon, locationType);
        stop.setStopCode(GTFSCSVReader.getOptional(rec, "stop_code"));
        stop.setStopDesc(GTFSCSVReader.getOptional(rec, "stop_desc"));
        stop.setZoneId(GTFSCSVReader.getOptional(rec, "zone_id"));
        stop.setParentStationGtfsId(GTFSCSVReader.getOptional(rec, "parent_station"));
        return stop;
    }

    public static Route mapRoute(long feedId, long agencyPk, CSVRecord rec, TransportMode defaultMode) {
        String routeId = GTFSCSVReader.getRequired(rec, "route_id");
        String shortName = GTFSCSVReader.getOptional(rec, "route_short_name");
        String longName = GTFSCSVReader.getOptional(rec, "route_long_name");
        int routeType = Integer.parseInt(GTFSCSVReader.getRequired(rec, "route_type"));
        TransportMode mode = resolveTransportMode(routeType, defaultMode);

        Route route = new Route(feedId, agencyPk, routeId, shortName, longName, routeType, mode);
        route.setRouteColor(normalizeHexColor(GTFSCSVReader.getOptional(rec, "route_color")));
        route.setRouteTextColor(normalizeHexColor(GTFSCSVReader.getOptional(rec, "route_text_color")));
        return route;
    }

    public static Trip mapTrip(long feedId, long routePk, Long calendarPk, CSVRecord rec) {
        String tripId = GTFSCSVReader.getRequired(rec, "trip_id");
        String serviceId = GTFSCSVReader.getRequired(rec, "service_id");
        String headsign = GTFSCSVReader.getOptional(rec, "trip_headsign");

        Trip trip = new Trip(feedId, routePk, calendarPk, tripId, serviceId, headsign);
        trip.setDirectionId(parseNullableInt(GTFSCSVReader.getOptional(rec, "direction_id")));
        trip.setShapeId(GTFSCSVReader.getOptional(rec, "shape_id"));
        trip.setTripShortName(GTFSCSVReader.getOptional(rec, "trip_short_name"));
        trip.setWheelchairAccessible(parseNullableInt(GTFSCSVReader.getOptional(rec, "wheelchair_accessible")));
        return trip;
    }

    public static StopTime mapStopTime(long feedId, long tripPk, long stopPk, CSVRecord rec) {
        int sequence = Integer.parseInt(GTFSCSVReader.getRequired(rec, "stop_sequence"));
        String arrRaw = GTFSCSVReader.getRequired(rec, "arrival_time");
        String depRaw = GTFSCSVReader.getRequired(rec, "departure_time");
        long arrSecs = GtfsTimeUtils.toSeconds(arrRaw);
        long depSecs = GtfsTimeUtils.toSeconds(depRaw);

        StopTime st = new StopTime(feedId, tripPk, stopPk, sequence, arrSecs, depSecs, arrRaw, depRaw);
        st.setTimepoint(parseNullableInt(GTFSCSVReader.getOptional(rec, "timepoint")));
        return st;
    }

    public static TransportMode resolveTransportMode(int gtfsRouteType, TransportMode fallback) {
        return switch (gtfsRouteType) {
            case 1 -> TransportMode.CHENNAI_METRO;
            case 2 -> (fallback == TransportMode.MRTS) ? TransportMode.MRTS : TransportMode.SUBURBAN_RAIL;
            case 3 -> TransportMode.MTC_BUS;
            default -> fallback;
        };
    }

    public static int parseIntOrDefault(String value, int defaultVal) {
        if (value == null || value.isBlank()) {
            return defaultVal;
        }
        return Integer.parseInt(value.trim());
    }

    public static Integer parseNullableInt(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return Integer.valueOf(value.trim());
    }

    private static String normalizeHexColor(String hex) {
        if (hex == null) {
            return null;
        }
        String cleaned = hex.startsWith("#") ? hex.substring(1) : hex;
        return cleaned.length() == 6 ? cleaned.toUpperCase() : null;
    }
}
