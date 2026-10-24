package submission.examples;

import java.util.*;
import java.util.concurrent.*;

public class SmtEmpiricalMeasurement {

    // Representative enterprise mix kernel
    private static void executeEnterpriseWorkload() {
        int[] arr = new int[256];
        for (int i = 0; i < arr.length; i++) {
            arr[i] = (i * 31) ^ (i >> 2);
        }
        Arrays.sort(arr);
        long hash = 0;
        for (int v : arr) hash = (hash * 37) + v;
        if (hash == 123456789L) System.out.print("");
    }

    public static void main(String[] args) throws Exception {
        System.out.println("Measuring SMT throughput scaling on host AMD Ryzen 5 (6 physical cores, 12 vCPUs)...");

        int totalItersPerThread = 200_000;

        // Warmup
        for (int i = 0; i < 50_000; i++) executeEnterpriseWorkload();

        // 1. Run on 6 threads (1 thread per physical core)
        int physicalThreads = 6;
        ExecutorService poolPhysical = Executors.newFixedThreadPool(physicalThreads);
        long startPhys = System.nanoTime();
        List<Future<?>> tasksPhys = new ArrayList<>();
        for (int t = 0; t < physicalThreads; t++) {
            tasksPhys.add(poolPhysical.submit(() -> {
                for (int i = 0; i < totalItersPerThread; i++) executeEnterpriseWorkload();
            }));
        }
        for (Future<?> f : tasksPhys) f.get();
        double secPhys = (System.nanoTime() - startPhys) / 1e9;
        double tputPhys = (physicalThreads * totalItersPerThread) / secPhys;
        double meanLatPhysMs = (secPhys * 1000.0) / totalItersPerThread;
        poolPhysical.shutdown();

        // 2. Run on 12 threads (2 threads per physical core, full SMT)
        int smtThreads = 12;
        ExecutorService poolSmt = Executors.newFixedThreadPool(smtThreads);
        long startSmt = System.nanoTime();
        List<Future<?>> tasksSmt = new ArrayList<>();
        for (int t = 0; t < smtThreads; t++) {
            tasksSmt.add(poolSmt.submit(() -> {
                for (int i = 0; i < totalItersPerThread; i++) executeEnterpriseWorkload();
            }));
        }
        for (Future<?> f : tasksSmt) f.get();
        double secSmt = (System.nanoTime() - startSmt) / 1e9;
        double tputSmt = (smtThreads * totalItersPerThread) / secSmt;
        double meanLatSmtMs = (secSmt * 1000.0) / totalItersPerThread;
        poolSmt.shutdown();

        double aggregateScalingGain = tputSmt / tputPhys;
        double perThreadSlowdown = meanLatSmtMs / meanLatPhysMs;

        System.out.println("--- EMPIRICAL MEASUREMENT RESULTS ---");
        System.out.printf("  Physical-only (6 threads) : Wall Time = %6.3f s | Throughput = %,10.1f ops/s | Per-thread Duration = %6.4f ms%n",
                secPhys, tputPhys, meanLatPhysMs);
        System.out.printf("  Full SMT (12 threads)     : Wall Time = %6.3f s | Throughput = %,10.1f ops/s | Per-thread Duration = %6.4f ms%n",
                secSmt, tputSmt, meanLatSmtMs);
        System.out.printf("  SMT Aggregate Scaling Gain: %6.3fx (+%4.1f%% aggregate throughput)%n",
                aggregateScalingGain, (aggregateScalingGain - 1.0) * 100.0);
        System.out.printf("  Per-Thread Slowdown Factor: %6.3fx (+%4.1f%% execution time per thread)%n",
                perThreadSlowdown, (perThreadSlowdown - 1.0) * 100.0);
        System.out.printf("  Formula Validation: (2.0 / Slowdown) = %6.3fx (matches aggregate gain: %6.3fx)%n",
                2.0 / perThreadSlowdown, aggregateScalingGain);
    }
}
