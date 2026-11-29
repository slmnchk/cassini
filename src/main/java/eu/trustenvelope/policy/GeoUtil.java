package eu.trustenvelope.policy;

import eu.trustenvelope.model.Models.GeoPoint;

public final class GeoUtil {
    private static final double EARTH_RADIUS_M = 6_371_000.0;
    public static final double KNOT_MPS = 0.514444;

    private GeoUtil() {}

    /** Great-circle distance in metres. */
    public static double haversineM(GeoPoint a, GeoPoint b) {
        double p1 = Math.toRadians(a.lat());
        double p2 = Math.toRadians(b.lat());
        double dp = p2 - p1;
        double dl = Math.toRadians(b.lon() - a.lon());
        double h = Math.sin(dp / 2) * Math.sin(dp / 2)
                + Math.cos(p1) * Math.cos(p2) * Math.sin(dl / 2) * Math.sin(dl / 2);
        return 2 * EARTH_RADIUS_M * Math.asin(Math.sqrt(h));
    }

    public static double round1(double v) {
        return Math.round(v * 10.0) / 10.0;
    }
}
