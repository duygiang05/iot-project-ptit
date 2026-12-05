package vn.edu.ptit.smartcane.service;

public final class GeofenceMath {
    private GeofenceMath() {}

    public static double distanceMeters(double lat1, double lon1, double lat2, double lon2) {
        double p1 = Math.toRadians(lat1), p2 = Math.toRadians(lat2);
        double dp = p2 - p1, dl = Math.toRadians(lon2 - lon1);
        double a = Math.pow(Math.sin(dp / 2), 2) +
                Math.cos(p1) * Math.cos(p2) * Math.pow(Math.sin(dl / 2), 2);
        a = Math.min(1.0, Math.max(0.0, a));
        return 2.0 * 6_371_000.0 * Math.atan2(Math.sqrt(a), Math.sqrt(1.0 - a));
    }

    public static String classify(double distanceM, double radiusM, Double accuracyM, double marginM) {
        double uncertainty = (accuracyM == null ? 0 : accuracyM) + marginM;
        if (distanceM > radiusM + uncertainty) return "OUTSIDE";
        if (distanceM < radiusM - uncertainty) return "INSIDE";
        return "UNKNOWN";
    }
}
