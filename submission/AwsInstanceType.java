package submission;

/**
 * Enum modeling real-world Amazon EC2 instance types and hardware specifications.
 * Covers Compute Optimized (c6i), General Purpose (m6i), Memory Optimized (r6i),
 * and High Performance Computing (hpc6id) instance families.
 */
public enum AwsInstanceType {
    // Compute Optimized (Intel Xeon 8375C @ 3.5 GHz)
    C6I_LARGE("c6i.large", 2, 4096.0, 3500.0),
    C6I_2XLARGE("c6i.2xlarge", 8, 16384.0, 3500.0),
    C6I_4XLARGE("c6i.4xlarge", 16, 32768.0, 3500.0),
    C6I_8XLARGE("c6i.8xlarge", 32, 65536.0, 3500.0),
    C6I_16XLARGE("c6i.16xlarge", 64, 131072.0, 3500.0),
    C6I_32XLARGE("c6i.32xlarge", 128, 262144.0, 3500.0),

    // General Purpose (Balanced CPU and Memory)
    M6I_16XLARGE("m6i.16xlarge", 64, 262144.0, 3500.0),
    M6I_32XLARGE("m6i.32xlarge", 128, 524288.0, 3500.0), // 512 GB RAM

    // Memory Optimized (Heavy caching & memory-intensive workloads)
    R6I_16XLARGE("r6i.16xlarge", 64, 524288.0, 3500.0),
    R6I_32XLARGE("r6i.32xlarge", 128, 1048576.0, 3500.0), // 1 TB RAM (1,048,576 MB)

    // High Performance Computing
    HPC6ID_32XLARGE("hpc6id.32xlarge", 64, 1048576.0, 3800.0);

    public final String apiName;
    public final int vCpuCores;       // Hardware execution threads (AWS vCPUs)
    public final int physicalCores;   // Physical CPU cores (1 physical core = 2 SMT vCPUs)
    public final double ramMb;
    public final double clockSpeedMhz;

    AwsInstanceType(String apiName, int vCpuCores, double ramMb, double clockSpeedMhz) {
        this.apiName = apiName;
        this.vCpuCores = vCpuCores;
        this.physicalCores = Math.max(1, vCpuCores / 2);
        this.ramMb = ramMb;
        this.clockSpeedMhz = clockSpeedMhz;
    }

    /**
     * Converts this EC2 instance type into a new Specs hardware object.
     * Maps each vCPU to a concurrent execution slot in the CPU core model.
     */
    public Specs toSpecs() {
        return new Specs(new RAM(this.ramMb),
                new CPU(this.clockSpeedMhz, this.vCpuCores, this.physicalCores, CpuArchitectureProfile.INTEL_ICELAKE_PROJECTED));
    }

    @Override
    public String toString() {
        return String.format("%s (%d vCPUs / %d physical cores, %.0f MB RAM, %.1f GHz)",
                apiName, vCpuCores, physicalCores, ramMb, clockSpeedMhz / 1000.0);
    }
}
