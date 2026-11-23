package submission;

/**
 * Bundles hardware specifications for a server: CPU and RAM.
 */
public class Specs {
    public final RAM Ram;//its in mb
    public final CPU Cpu;//in Megahrtz
    //!dev notes: add var for cores also -- no i see cores livie in cpu but then we should add something here also
    //? more specs?

    
    public Specs(RAM ram, CPU cpu) {
        if (ram == null || cpu == null) {
            throw new IllegalArgumentException("RAM and CPU cannot be null");
        }
        this.Ram = ram;
        this.Cpu = cpu;
    }

    public static Specs standard(double ramMb, double clockSpeedMhz, int cores) {
        return new Specs(new RAM(ramMb), new CPU(clockSpeedMhz, cores));
    }

    // Factory presets for easy cluster construction
    public static Specs entryTier() {
        return standard(8192.0, 2400.0, 4); // 8GB RAM, 4 cores @ 2.4 GHz
    }

    public static Specs midTier() {
        return standard(16384.0, 3200.0, 8); // 16GB RAM, 8 cores @ 3.2 GHz
    }

    public static Specs highPerformance() {
        return standard(65536.0, 3800.0, 32); // 64GB RAM, 32 cores @ 3.8 GHz
    }

    public void reset() {
        Ram.reset();
        Cpu.reset();
    }

    @Override
    public String toString() {
        return String.format("Specs[%s, %s]", Cpu, Ram);
    }
}
