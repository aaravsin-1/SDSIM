package submission;

/**
 * Geographic locations with real-world coordinates (latitude and longitude).
 * Used for network propagation delay modeling and latency-aware routing.
 * Maps directly to major global cloud data center regions (AWS, GCP, Azure).
 */
public enum Location {
    // Indian Cloud Region (ap-south-1)
    MUMBAI(19.0760, 72.8777, "ap-south-1"),
    DELHI(28.6139, 77.2090, "in-north-1"),
    BENGALURU(12.9716, 77.5946, "in-south-1"),
    HYDERABAD(17.3850, 78.4867, "ap-south-2"),
    CHENNAI(13.0827, 80.2707, "in-south-2"),

    // Asia-Pacific Regions
    SINGAPORE(1.3521, 103.8198, "ap-southeast-1"),
    TOKYO(35.6762, 139.6503, "ap-northeast-1"),

    // Europe Regions
    FRANKFURT(50.1109, 8.6821, "eu-central-1"),
    IRELAND(53.3498, -6.2603, "eu-west-1"),

    // US Regions
    US_EAST(39.0438, -77.4874, "us-east-1"),      // N. Virginia
    US_WEST(45.8399, -119.7006, "us-west-2");    // Oregon

    public final double latitude;
    public final double longitude;
    public final String awsRegionCode;

    // Approximate speed of light in optical fiber (~200,000 km/s)
    private static final double FIBER_SPEED_KM_PER_S = 200000.0;
    private static final double EARTH_RADIUS_KM = 6371.0;
    // Base router processing jitter/overhead in seconds
    private static final double BASE_ROUTING_OVERHEAD_S = 0.002;

    Location(double latitude, double longitude, String awsRegionCode) {
        this.latitude = latitude;
        this.longitude = longitude;
        this.awsRegionCode = awsRegionCode;
    }

    Location(double latitude, double longitude) {
        this(latitude, longitude, "custom");
    }

    /**
     * Calculates great-circle distance between two locations using the Haversine formula.
     * @return distance in kilometers.
     */
    public double distanceKm(Location other) {
        if (other == null || this == other) {
            return 0.0;
        }

        double lat1Rad = Math.toRadians(this.latitude);
        double lon1Rad = Math.toRadians(this.longitude);
        double lat2Rad = Math.toRadians(other.latitude);
        double lon2Rad = Math.toRadians(other.longitude);

        double deltaLat = lat2Rad - lat1Rad;
        double deltaLon = lon2Rad - lon1Rad;

        double a = Math.sin(deltaLat / 2) * Math.sin(deltaLat / 2)
                 + Math.cos(lat1Rad) * Math.cos(lat2Rad)
                 * Math.sin(deltaLon / 2) * Math.sin(deltaLon / 2);

        double c = 2 * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a));
        return EARTH_RADIUS_KM * c;
    }

    /**
     * Estimates propagation delay (network latency) in seconds between two locations.
     * Combines distance over optical fiber speed + routing overhead.
     */
    public double propagationDelaySeconds(Location other) {
        if (other == null || this == other) {
            return 0.0005; // 0.5ms local intra-datacenter latency
        }
        double dist = distanceKm(other);
        return (dist / FIBER_SPEED_KM_PER_S) + BASE_ROUTING_OVERHEAD_S;
    }
}
