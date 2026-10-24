package submission;

/**
 * CPU hardware model with clock speed and virtual core concurrency.
 */
public class CPU {
    public final double clockspeed; // in MHz (e.g. 3500.0 for 3.5 GHz)
    public final int cores;         // total CPU cores
    private int activeCores;        // currently busy cores

    public final int physicalCores;

    public CPU(double clockspeed, int cores, int physicalCores) {
        if (cores <= 0) {
            throw new IllegalArgumentException("CPU must have at least 1 core, got: " + cores);
        }
        if (clockspeed <= 0) {
            throw new IllegalArgumentException("Clock speed must be positive, got: " + clockspeed);
        }
        this.clockspeed = clockspeed;
        this.cores = cores;
        this.physicalCores = physicalCores > 0 ? physicalCores : Math.max(1, cores / 2);
        this.activeCores = 0;
    }

    public CPU(double clockspeed, int cores) {
        this(clockspeed, cores, Math.max(1, cores / 2));
    }

    /**
     * Calculates the time duration (in seconds) required to process work complexity.
     * Dimensional Analysis:
     *   complexity: Megacycles (10^6 clock cycles)
     *   clockspeed: MHz (10^6 cycles per second)
     *   Duration = (complexity * 10^6 cycles) / (clockspeed * 10^6 cycles/s) = complexity / clockspeed seconds.
     *
     * SMT Contention Modeling:
     *   When active threads exceed physical cores, sibling hyperthreads share execution pipelines,
     *   increasing duration by up to 35% under full saturation (reflecting real ~1.30-1.35x aggregate SMT scaling).
     */
    public synchronized double calculateDuration(double complexity) {
        if (complexity <= 0) return 0.0001;
        double baseDuration = complexity / clockspeed;

        if (cores > physicalCores && activeCores > physicalCores) {
            double smtContentionRatio = (double) (activeCores - physicalCores) / (cores - physicalCores);
            double smtSlowdownFactor = 1.0 + (0.35 * smtContentionRatio);
            return baseDuration * smtSlowdownFactor;
        }

        return baseDuration;
    }

    public synchronized boolean hasIdleCore() {
        return activeCores < cores;
    }

    public synchronized boolean acquireCore() {
        if (activeCores < cores) {
            activeCores++;
            return true;
        }
        return false;
    }

    public synchronized void releaseCore() {
        if (activeCores > 0) {
            activeCores--;
        }
    }

    public synchronized int getActiveCores() {
        return activeCores;
    }

    public synchronized int getIdleCores() {
        return cores - activeCores;
    }

    public synchronized double getCoreUtilization() {
        return (double) activeCores / cores;
    }

    public synchronized void reset() {
        this.activeCores = 0;
    }

    @Override
    public String toString() {
        return String.format("CPU[%.1fMHz, %d cores (%d busy)]", clockspeed, cores, activeCores);
    }
}
