package submission;

/**
 * RAM hardware model tracking memory capacity, allocation, and overload conditions.
 */
public class RAM {
    public final double ram;   // Total RAM capacity in MB (e.g. 16000.0 for 16GB)
    public final double speed; // Bus speed in MHz (optional metadata)
    private double usedRam;    // Currently consumed RAM in MB

    public RAM(double ram, double speed) {
        if (ram <= 0) {
            throw new IllegalArgumentException("RAM capacity must be positive, got: " + ram);
        }
        this.ram = ram;
        this.speed = speed;
        this.usedRam = 0.0;
    }

    public RAM(double ram) {
        this(ram, 3200.0);
    }

    public synchronized boolean canAllocate(double mb) {
        return (usedRam + mb) <= ram;
    }

    public synchronized boolean allocate(double mb) {
        if (canAllocate(mb)) {
            usedRam += mb;
            return true;
        }
        return false;
    }

    public synchronized void free(double mb) {
        usedRam = Math.max(0.0, usedRam - mb);
    }

    public synchronized double getUsedRam() {
        return usedRam;
    }

    public synchronized double getAvailableRam() {
        return Math.max(0.0, ram - usedRam);
    }

    public synchronized double getUtilizationPercent() {
        return (usedRam / ram) * 100.0;
    }

    public synchronized void reset() {
        this.usedRam = 0.0;
    }

    @Override
    public String toString() {
        return String.format("RAM[%.0fMB total, %.1fMB used (%.1f%%)]", ram, usedRam, getUtilizationPercent());
    }
}
