package submission;

/**
 * CPU hardware model with clock speed and virtual core concurrency.
 */
public class CPU {
    public final double clockspeed; // in MHz (e.g. 3500.0 for 3.5 GHz)
    public final int cores;         // total CPU cores
    private int activeCores;        // currently busy cores

    public final int physicalCores;
    public final double smtAggregateScalingGain; // Expected multi-core throughput gain from SMT (e.g. 1.30 = +30% aggregate throughput)
    public final CpuArchitectureProfile architectureProfile;

    public CPU(double clockspeed, int cores, int physicalCores, CpuArchitectureProfile profile) {
        if (cores <= 0) {
            throw new IllegalArgumentException("CPU must have at least 1 core, got: " + cores);
        }
        if (clockspeed <= 0) {
            throw new IllegalArgumentException("Clock speed must be positive, got: " + clockspeed);
        }
        this.clockspeed = clockspeed;
        this.cores = cores;
        this.physicalCores = physicalCores > 0 ? physicalCores : Math.max(1, cores / 2);
        this.architectureProfile = profile != null ? profile : CpuArchitectureProfile.INTEL_ICELAKE_PROJECTED;
        this.smtAggregateScalingGain = this.architectureProfile.smtAggregateScalingGain;
        this.activeCores = 0;
    }

    public CPU(double clockspeed, int cores, int physicalCores, double smtAggregateScalingGain) {
        if (cores <= 0) {
            throw new IllegalArgumentException("CPU must have at least 1 core, got: " + cores);
        }
        if (clockspeed <= 0) {
            throw new IllegalArgumentException("Clock speed must be positive, got: " + clockspeed);
        }
        this.clockspeed = clockspeed;
        this.cores = cores;
        this.physicalCores = physicalCores > 0 ? physicalCores : Math.max(1, cores / 2);
        // A gain of 1.0 (or less) means no SMT benefit: hyperthreads add no throughput and no slowdown
        this.smtAggregateScalingGain = smtAggregateScalingGain > 0.0 ? smtAggregateScalingGain : 1.30;
        this.architectureProfile = (Math.abs(smtAggregateScalingGain - 1.35) < 0.02)
                ? CpuArchitectureProfile.AMD_ZEN3_MEASURED
                : (smtAggregateScalingGain <= 1.05 ? CpuArchitectureProfile.GENERIC_UNTHREADED : CpuArchitectureProfile.INTEL_ICELAKE_PROJECTED);
        this.activeCores = 0;
    }

    public CPU(double clockspeed, int cores, int physicalCores) {
        this(clockspeed, cores, physicalCores, 1.30);
    }

    public CPU(double clockspeed, int cores) {
        this(clockspeed, cores, Math.max(1, cores / 2), 1.30);
    }

    /**
     * Sustained throughput of the CPU in unthreaded-core equivalents when every vCPU is busy.
     * E.g. 64 vCPUs on 32 physical cores with gamma = 1.30 deliver 41.6 core-equivalents.
     */
    public double getEffectiveCoreCapacity() {
        if (cores <= physicalCores || smtAggregateScalingGain <= 1.0) {
            return cores;
        }
        double maxSlowdown = 2.0 / smtAggregateScalingGain;
        return cores / maxSlowdown;
    }

    /**
     * Calculates the time duration (in seconds) required to process work complexity.
     * Dimensional Analysis:
     *   complexity: Reference-Clock-Equivalent Megacycles (RC-MC, 10^6 nominal cycles)
     *   clockspeed: MHz (10^6 cycles per second)
     *   Base Duration = (complexity * 10^6 cycles) / (clockspeed * 10^6 cycles/s) = complexity / clockspeed seconds.
     *
     * Exact SMT Contention Arithmetic:
     *   When active execution threads exceed physical cores, sibling hyperthreads share execution pipelines.
     *   If a dual-threaded core yields an aggregate throughput scaling gain of gamma (e.g. 1.30x or +30%),
     *   then when both threads are fully active, each thread runs at (gamma / 2.0) of a single core's throughput.
     *   The corresponding per-thread duration penalty is:
     *     maxSlowdown = 2.0 / gamma  (e.g. 2.0 / 1.30 = 1.5385x duration penalty, or +53.85% execution time).
     *   Under partial saturation, contention scales linearly with the fraction of sharing cores:
     *     contentionRatio = (activeCores - physicalCores) / (cores - physicalCores)
     *     smtSlowdownFactor = 1.0 + (maxSlowdown - 1.0) * contentionRatio
     *   A gain of 1.0 (e.g. GENERIC_UNTHREADED) disables the SMT model entirely.
     *   The duration is fixed when the request starts, using the core occupancy at that instant.
     */
    public synchronized double calculateDuration(double complexity) {
        if (complexity <= 0) return 0.0001;
        double baseDuration = complexity / clockspeed;

        if (cores > physicalCores && activeCores > physicalCores && smtAggregateScalingGain > 1.0) {
            double maxSlowdown = 2.0 / smtAggregateScalingGain;
            double smtContentionRatio = (double) (activeCores - physicalCores) / (cores - physicalCores);
            double smtSlowdownFactor = 1.0 + ((maxSlowdown - 1.0) * smtContentionRatio);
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
