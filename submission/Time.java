package submission;

/**
 * Encapsulates simulation virtual time in seconds.
 * Provides immutable arithmetic and formatting.
 */
public class Time implements Comparable<Time> {
    public final double time; // virtual time in seconds

    public Time(double time) {
        this.time = time;
    }

    public static Time zero() {
        return new Time(0.0);
    }

    public static Time ofSeconds(double sec) {
        return new Time(sec);
    }

    public static Time ofMillis(double ms) {
        return new Time(ms / 1000.0);
    }

    public Time plus(double secondsDelta) {
        return new Time(this.time + secondsDelta);
    }

    public Time plus(Time other) {
        return new Time(this.time + (other != null ? other.time : 0.0));
    }

    public double minus(Time other) {
        return this.time - (other != null ? other.time : 0.0);
    }

    @Override
    public int compareTo(Time o) {
        return Double.compare(this.time, o.time);
    }

    @Override
    public String toString() {
        if (time < 1e-6) {
            return String.format("%.2f ns", time * 1e9);
        } else if (time < 1e-3) {
            return String.format("%.2f µs", time * 1e6);
        } else if (time < 1.0) {
            return String.format("%.2f ms", time * 1e3);
        } else {
            return String.format("%.4f s", time);
        }
    }
}
