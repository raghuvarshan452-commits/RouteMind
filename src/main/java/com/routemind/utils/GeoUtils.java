package com.routemind.utils;

/**
 * Geographic coordinate utilities using the Haversine formula.
 */
public final class GeoUtils {

    private static final double EARTH_RADIUS_METERS = 6_371_000.0;

    private GeoUtils() {
        // Utility class; prevent instantiation.
    }

    /**
     * Computes the great-circle distance in meters between two WGS84 coordinates.
     *
     * @param lat1 latitude of point 1 in degrees
     * @param lon1 longitude of point 1 in degrees
     * @param lat2 latitude of point 2 in degrees
     * @param lon2 longitude of point 2 in degrees
     * @return distance in meters
     */
    public static double haversineMeters(double lat1, double lon1, double lat2, double lon2) {
        double phi1 = Math.toRadians(lat1);
        double phi2 = Math.toRadians(lat2);
        double dPhi = Math.toRadians(lat2 - lat1);
        double dLambda = Math.toRadians(lon2 - lon1);

        double sinHalfDPhi = Math.sin(dPhi / 2.0);
        double sinHalfDLambda = Math.sin(dLambda / 2.0);

        double a = (sinHalfDPhi * sinHalfDPhi)
                + Math.cos(phi1) * Math.cos(phi2) * (sinHalfDLambda * sinHalfDLambda);
        double c = 2.0 * Math.atan2(Math.sqrt(a), Math.sqrt(Math.max(0.0, 1.0 - a)));
        return EARTH_RADIUS_METERS * c;
    }

    /**
     * Returns {@code true} if the coordinate pair lies within valid WGS84 bounds.
     */
    public static boolean isValidCoordinate(double latitude, double longitude) {
        return !Double.isNaN(latitude) && !Double.isNaN(longitude)
                && latitude >= -90.0 && latitude <= 90.0
                && longitude >= -180.0 && longitude <= 180.0;
    }
}
