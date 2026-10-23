package submission;

/**
 * Resolution defines time units for the discrete event simulation clock.
 */
public enum Resolution {
    NS("NS", 1e-9),
    US("US", 1e-6),
    MS("MS", 1e-3),
    S("S", 1.0);

    private final String code;
    private final double seconds;

    Resolution(String code, double seconds) {
        this.code = code;
        this.seconds = seconds;
    }

    public String getCode() {
        return code;
    }

    public double getSeconds() {
        return seconds;
    }

    /**
     * Parses a string representation like "NS", "MS", "S", "US".
     */
    public static Resolution fromString(String str) {
        if (str == null) return S;
        return switch (str.trim().toUpperCase()) {
            case "NS" -> NS;
            case "US" -> US;
            case "MS" -> MS;
            case "S", "SEC", "SECOND", "SECONDS" -> S;
            default -> S;
        };
    }
}
