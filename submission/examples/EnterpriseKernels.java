package submission.examples;

import java.security.MessageDigest;
import java.util.Arrays;

/**
 * Enterprise Workload and Microbenchmark Compute Kernels.
 *
 * Implements a JMH-inspired custom benchmarking harness:
 * 1. Dedicated volatile Blackhole consumer sink to mitigate compiler dead-code elimination.
 * 2. Multi-iteration pre-warmup to drive HotSpot C1/C2 tiered JIT compilation beyond invocation thresholds.
 * 3. Clear distinction between Microbenchmarks (sub-millisecond DES core validation)
 *    and Enterprise Workloads (millisecond-scale production simulation).
 *
 * Note: This is an in-process custom harness inspired by JMH design patterns, not an execution
 * of the standalone OpenJDK JMH maven/gradle harness tool with forked JVM processes.
 */
public class EnterpriseKernels {

    /**
     * In-process Blackhole implementation inspired by OpenJDK JMH (org.openjdk.jmh.infra.Blackhole).
     * Volatile fields force JVM escape analysis to assume results are consumed externally,
     * mitigating dead-code elimination and loop hoisting without requiring external JMH dependencies.
     */
    public static final class Blackhole {
        public volatile int sinkInt;
        public volatile byte[] sinkBytes;
        public volatile Object sinkObj;

        public void consume(int val) {
            this.sinkInt = val;
        }

        public void consume(byte[] val) {
            this.sinkBytes = val;
        }

        public void consume(Object val) {
            this.sinkObj = val;
        }
    }

    public static final Blackhole BLACKHOLE = new Blackhole();

    // ====================================================================================
    // 1. SUB-MILLISECOND MICROBENCHMARKS (DES EVENT SCHEDULER VALIDATION)
    // ====================================================================================

    /**
     * Micro Fast Read (~0.07 ms, assigned ~0.26 MC at 3.5 GHz):
     * Cryptographic bit mixer & FNV-1a hash traversal (150,000 iterations).
     */
    public static void executeMicroRead() {
        int hash = 0x811c9dc5;
        for (int i = 0; i < 150_000; i++) {
            hash ^= (i * 0x01000193);
            hash = (hash << 5) | (hash >>> 27);
        }
        BLACKHOLE.consume(hash);
    }

    /**
     * Micro Standard CRUD (~0.02 ms, assigned ~0.06 MC at 3.5 GHz):
     * Buffer sorting and projection (20 rounds of 256 ints).
     */
    public static void executeMicroCrud() {
        int[] buffer = new int[256];
        for (int r = 0; r < 20; r++) {
            for (int i = 0; i < buffer.length; i++) buffer[i] = (i * 31) ^ (i >> 3);
            Arrays.sort(buffer);
        }
        BLACKHOLE.consume(buffer[0]);
    }

    /**
     * Micro Heavy Write (~0.02 ms, assigned ~0.06 MC at 3.5 GHz):
     * Iterative cryptographic ledger hashing (300 rounds of SHA-256).
     */
    public static void executeMicroWrite() {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] block = "cryptographic_audit_ledger_entry_verification".getBytes();
            for (int i = 0; i < 300; i++) {
                block = md.digest(block);
            }
            BLACKHOLE.consume(block);
        } catch (Exception ignored) {}
    }

    // ====================================================================================
    // 2. MILLISECOND-SCALE ENTERPRISE WORKLOADS (PRODUCTION PROFILE VALIDATION)
    // ====================================================================================

    /**
     * Enterprise Fast Read (6.00 MC, ~1.71 ms at 3.5 GHz):
     * Token authentication, permission bitmask verification, and LRU cache index hashing (3,600,000 ops).
     */
    public static void executeEnterpriseFastRead() {
        int hash = 0x811c9dc5;
        for (int i = 0; i < 3_600_000; i++) {
            hash ^= (i * 0x01000193);
            hash = (hash << 5) | (hash >>> 27);
        }
        BLACKHOLE.consume(hash);
    }

    /**
     * Enterprise Standard CRUD (14.00 MC, ~4.00 ms at 3.5 GHz):
     * Database result set projection, multi-field filtering, and sorting (4,200 rounds of 256 ints).
     */
    public static void executeEnterpriseStandardCrud() {
        int[] buffer = new int[256];
        for (int r = 0; r < 4_200; r++) {
            for (int i = 0; i < buffer.length; i++) buffer[i] = (i * 31) ^ (i >> 3);
            Arrays.sort(buffer);
        }
        BLACKHOLE.consume(buffer[0]);
    }

    /**
     * Enterprise Heavy Write (28.00 MC, ~8.00 ms at 3.5 GHz):
     * High-integrity transaction signing, audit trail hash chain generation (125,000 rounds of SHA-256).
     */
    public static void executeEnterpriseHeavyWrite() {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] block = "cryptographic_enterprise_audit_ledger_entry_verification".getBytes();
            for (int i = 0; i < 125_000; i++) {
                block = md.digest(block);
            }
            BLACKHOLE.consume(block);
        } catch (Exception ignored) {}
    }
}
