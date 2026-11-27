package com.datingapp.explore;

/**
 * Turns a distance into a rough description. Exact distances are never returned: combined with a known
 * position, they would let someone triangulate where another user lives.
 */
final class DistanceBuckets {

    private static final int[] LIMITS_KM = {2, 5, 10, 25, 50, 100};

    private DistanceBuckets() {
    }

    static String describe(Double meters) {
        if (meters == null) {
            return null;
        }
        double km = meters / 1000.0;
        for (int limit : LIMITS_KM) {
            if (km < limit) {
                return "Less than " + limit + " km away";
            }
        }
        return "More than 100 km away";
    }
}
