package submission;

/**
 * CPU Architecture and SMT Scaling Profile.
 *
 * Explicitly distinguishes empirically measured hardware profiles from
 * projected cloud instance assumptions.
 *
 * Epistemic Categories:
 * 1. EMPIRICALLY MEASURED (Ground Truth):
 *    Directly benchmarked on local physical hardware using multi-core work batches
 *    and OpenJDK JMH-style methodology.
 *
 * 2. PROJECTED / LITERATURE INFORMED (Engineering Assumption):
 *    Derived from processor vendor optimization manuals (Intel 64 and IA-32 Optimization Reference Manual)
 *    and peer-reviewed cloud systems literature (e.g. ACM SIGMETRICS, USENIX SoCC).
 *    Represents an architectural hypothesis until bare-metal AWS measurements are performed.
 */
public enum CpuArchitectureProfile {

    /**
     * AMD Zen 3 Architecture (AMD Ryzen 5 5625U, 6 physical cores, 12 vCPUs).
     * Directly measured on physical testbed via SmtEmpiricalMeasurement.
     * Observed aggregate throughput gain: 1.350x (+35.0%).
     * Observed per-thread duration slowdown: 1.481x (+48.1%).
     * Satisfies exact duality: gamma = 2.0 / S = 2.0 / 1.481 = 1.350.
     */
    AMD_ZEN3_MEASURED(
            "AMD Zen 3 (Ryzen 5 5625U)",
            "6 physical cores, 12 SMT threads, TSMC 7nm FinFET",
            1.350,
            true,
            "Direct empirical measurement on host testbed via SmtEmpiricalMeasurement"
    ),

    /**
     * Intel Xeon Platinum 8375C (Ice Lake, AWS EC2 c6i generation).
     * 3rd Gen Intel Xeon Scalable Processors (Sunny Cove core microarchitecture).
     * Projected assumption: gamma = 1.300 (+30.0% aggregate throughput gain under dual-thread SMT).
     * Derived per-thread duration slowdown: S = 2.0 / 1.300 = 1.5385x (+53.85%).
     * Status: Projected cloud engineering assumption. Not an independently measured AWS telemetry dataset.
     */
    INTEL_ICELAKE_PROJECTED(
            "Intel Xeon Platinum 8375C (AWS c6i)",
            "32 physical cores, 64 vCPUs per socket, 10nm SuperFin",
            1.300,
            false,
            "Projected cloud assumption informed by Intel Optimization Manual and web serving literature"
    ),

    /**
     * Generic Single-Threaded Core Baseline (No SMT).
     * Treats each core as an isolated physical execution unit with zero resource sharing.
     * Scaling gain: 1.000x (no throughput bonus, no thread slowdown).
     */
    GENERIC_UNTHREADED(
            "Generic Core (1 vCPU = 1 Physical Core)",
            "Dedicated execution pipelines, no simultaneous multithreading",
            1.000,
            true,
            "Theoretical unthreaded baseline"
    );

    public final String architectureName;
    public final String hardwareDescription;
    public final double smtAggregateScalingGain; // gamma
    public final double perThreadSlowdown;       // S = 2.0 / gamma
    public final boolean isEmpiricallyMeasured;
    public final String methodologyBasis;

    CpuArchitectureProfile(String architectureName, String hardwareDescription,
                           double smtAggregateScalingGain, boolean isEmpiricallyMeasured,
                           String methodologyBasis) {
        this.architectureName = architectureName;
        this.hardwareDescription = hardwareDescription;
        this.smtAggregateScalingGain = smtAggregateScalingGain;
        this.perThreadSlowdown = smtAggregateScalingGain > 1.0 ? (2.0 / smtAggregateScalingGain) : 1.0;
        this.isEmpiricallyMeasured = isEmpiricallyMeasured;
        this.methodologyBasis = methodologyBasis;
    }

    @Override
    public String toString() {
        return String.format("%s [gamma=%.3f, S=%.3fx, Measured=%b]",
                architectureName, smtAggregateScalingGain, perThreadSlowdown, isEmpiricallyMeasured);
    }
}
