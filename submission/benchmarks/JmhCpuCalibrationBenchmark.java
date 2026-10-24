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
     * Benchmark 1A: Canonical Fast Read / Hashing
     * Evaluates canonical EnterpriseKernels.executeEnterpriseFastRead().
     */
    @Benchmark
    public void fastReadHashing(Blackhole bh) {
        int hash = submission.examples.EnterpriseKernels.executeEnterpriseFastRead();
        bh.consume(hash);
    }

    /**
     * Benchmark 1B: Canonical Sorting and Projection
     * Evaluates canonical EnterpriseKernels.executeEnterpriseStandardCrud().
     */
    @Benchmark
    public void sortingProjection(Blackhole bh) {
        int val = submission.examples.EnterpriseKernels.executeEnterpriseStandardCrud();
        bh.consume(val);
    }

    /**
     * Benchmark 1C: Canonical Cryptographic SHA-256 Ledger
     * Evaluates canonical EnterpriseKernels.executeEnterpriseHeavyWrite().
     */
    @Benchmark
    public void cryptographicSha256(Blackhole bh) {
        byte[] block = submission.examples.EnterpriseKernels.executeEnterpriseHeavyWrite();
        bh.consume(block);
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
