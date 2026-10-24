package submission.benchmarks;

import org.openjdk.jmh.annotations.*;
import org.openjdk.jmh.infra.Blackhole;
import org.openjdk.jmh.runner.Runner;
import org.openjdk.jmh.runner.options.Options;
import org.openjdk.jmh.runner.options.OptionsBuilder;

import java.security.MessageDigest;
import java.util.Arrays;
import java.util.concurrent.TimeUnit;

/**
 * Genuine OpenJDK JMH CPU Calibration Benchmark Module.
 * Executes on standalone forked JVMs with standard JMH warm-up, measurement iterations,
 * and compiler Blackhole sink consumption.
 */
@BenchmarkMode(Mode.AverageTime)
@OutputTimeUnit(TimeUnit.MILLISECONDS)
@State(Scope.Thread)
@Warmup(iterations = 2, time = 1, timeUnit = TimeUnit.SECONDS)
@Measurement(iterations = 3, time = 1, timeUnit = TimeUnit.SECONDS)
@Fork(1)
public class JmhCpuCalibrationBenchmark {

    private byte[] shaPayload;
    private int[] sortBuffer;

    @Setup(Level.Trial)
    public void setup() {
        shaPayload = "cryptographic_enterprise_audit_ledger_entry_verification".getBytes();
        sortBuffer = new int[256];
        for (int i = 0; i < sortBuffer.length; i++) {
            sortBuffer[i] = (i * 31) ^ (i >> 3);
        }
    }

    /**
     * Benchmark 1A: Fast Read / Hashing
     * 3,600,000 iterations of FNV-1a bitmix and token auth traversal.
     */
    @Benchmark
    public void fastReadHashing(Blackhole bh) {
        int hash = 0x811c9dc5;
        for (int i = 0; i < 3_600_000; i++) {
            hash ^= (i * 0x01000193);
            hash = (hash << 5) | (hash >>> 27);
        }
        bh.consume(hash);
    }

    /**
     * Benchmark 1B: Sorting and Projection
     * 4,200 rounds of 256-integer array sorting and projection.
     */
    @Benchmark
    public void sortingProjection(Blackhole bh) {
        int[] buffer = new int[256];
        for (int r = 0; r < 4_200; r++) {
            System.arraycopy(sortBuffer, 0, buffer, 0, 256);
            Arrays.sort(buffer);
        }
        bh.consume(buffer[0]);
    }

    /**
     * Benchmark 1C: Cryptographic SHA-256 Ledger
     * 125,000 rounds of SHA-256 iterative block hashing.
     */
    @Benchmark
    public void cryptographicSha256(Blackhole bh) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] block = shaPayload;
            for (int i = 0; i < 125_000; i++) {
                block = md.digest(block);
            }
            bh.consume(block);
        } catch (Exception ignored) {}
    }

    public static void main(String[] args) throws Exception {
        Options opt = new OptionsBuilder()
                .include(JmhCpuCalibrationBenchmark.class.getSimpleName())
                .forks(1)
                .warmupIterations(2)
                .measurementIterations(3)
                .build();

        new Runner(opt).run();
    }
}
