package submission;

/**
 * CPU hardware model with clock speed and virtual core concurrency.
 */
public class CPU {
    public final double clockspeed; // in MHz (e.g. 3500.0 for 3.5 GHz)
    public final int cores;         // total CPU cores
    private int activeCores;        // currently busy cores

    public CPU(double clockspeed, int cores) {
        if (cores <= 0) {
            throw new IllegalArgumentException("CPU must have at least 1 core, got: " + cores);
        }
        if (clockspeed <= 0) {
            throw new IllegalArgumentException("Clock speed must be positive, got: " + clockspeed);
        }
        this.clockspeed = clockspeed;
        this.cores = cores;
        this.activeCores = 0;
    }

    /**
     * Calculates the time duration (in seconds) required to process work complexity.
     * Dimensional Analysis:
     *   complexity: Megacycles (10^6 clock cycles)
     *   clockspeed: MHz (10^6 cycles per second)
     *   Duration = (complexity * 10^6 cycles) / (clockspeed * 10^6 cycles/s) = complexity / clockspeed seconds.
     */
    public double calculateDuration(double complexity) {
        if (complexity <= 0) return 0.0001;
        return complexity / clockspeed;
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
