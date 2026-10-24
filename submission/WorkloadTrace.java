package submission;

import java.util.*;

/**
 * Pre-generated, immutable workload trace generator and container.
 * Supports both:
 *  1. Open Workload Model: Stochastic Poisson arrivals with arrival rate lambda (RPS).
 *  2. Closed Workload Model: Interactive user population N with think time Z and dynamic closed-loop feedback.
 *
 * Guarantees zero RNG divergence by generating the complete trace before benchmark execution.
 * All candidate architectures evaluate the exact same sequence of requests.
 */
public class WorkloadTrace {

    public enum WorkloadType {
        OPEN_POISSON,
        CLOSED_INTERACTIVE
    }

    public static class TransactionMix {
        public final String name;
        public final double probability;
        public final double complexityMegacycles;
        public final double ramMb;

        public TransactionMix(String name, double probability, double complexityMegacycles, double ramMb) {
            this.name = name;
            this.probability = probability;
            this.complexityMegacycles = complexityMegacycles;
            this.ramMb = ramMb;
        }
    }

    // Calibrated production enterprise microservice transaction mixture
    public static final List<TransactionMix> STANDARD_ENTERPRISE_MIX = List.of(
            new TransactionMix("Fast Cached Read (e.g. Session / Token)", 0.70, 6.0, 16.0),
            new TransactionMix("Standard CRUD (e.g. Account Query / Balance)", 0.20, 14.0, 32.0),
            new TransactionMix("Heavy Transactional Write (e.g. Settlement / Audit)", 0.10, 28.0, 64.0)
    );

    /**
     * Generates a pre-computed Open Workload trace with stochastic Poisson inter-arrivals.
     */
    public static ArrayList<Request> generateOpenTrace(int totalRequests, double arrivalRateRps,
                                                       List<TransactionMix> mix,
                                                       Map<Location, Double> geoDistribution,
                                                       long seed) {
        Random rng = new Random(seed);
        ArrayList<Request> trace = new ArrayList<>(totalRequests);
        double currentTime = 0.0;

        for (int i = 0; i < totalRequests; i++) {
            // Memoryless Poisson inter-arrival time: delta_t = -ln(U) / lambda
            double u = Math.max(1e-9, rng.nextDouble());
            double deltaT = -Math.log(u) / arrivalRateRps;
            currentTime += deltaT;

            // Sample transaction type from calibrated mixture
            TransactionMix t = sampleMix(mix, rng);
            // Apply +/- 15% Gaussian jitter to complexity and RAM
            double comp = Math.max(0.01, t.complexityMegacycles * Math.max(0.1, 1.0 + rng.nextGaussian() * 0.15));
            double ram = Math.max(1.0, t.ramMb * Math.max(0.1, 1.0 + rng.nextGaussian() * 0.15));

            Location loc = sampleLocation(geoDistribution, rng);
            trace.add(new Request("req-" + i, new Work(ram, comp), new Time(currentTime), loc));
        }

        return trace;
    }

    /**
     * Generates a pre-computed Closed Workload trace for N concurrent active users.
     * In a closed system: User Session Cycle = Think Time Z + System Response Time R.
     * Little's Law: X = N / (Z + R).
     */
    public static ArrayList<Request> generateClosedTrace(int concurrentUsers, double userThinkTimeSeconds,
                                                         int requestsPerUser,
                                                         List<TransactionMix> mix,
                                                         Map<Location, Double> geoDistribution,
                                                         long seed) {
        Random rng = new Random(seed);
        int totalRequests = concurrentUsers * requestsPerUser;
        ArrayList<Request> trace = new ArrayList<>(totalRequests);

        // Model each user's timeline independently
        for (int u = 0; u < concurrentUsers; u++) {
            Location userLoc = sampleLocation(geoDistribution, rng);
            // Stagger initial session start times over first think interval
            double userTime = rng.nextDouble() * userThinkTimeSeconds;

            for (int r = 0; r < requestsPerUser; r++) {
                TransactionMix t = sampleMix(mix, rng);
                double comp = Math.max(2.0, t.complexityMegacycles * (1.0 + rng.nextGaussian() * 0.15));
                double ram = Math.max(8.0, t.ramMb * (1.0 + rng.nextGaussian() * 0.15));

                trace.add(new Request("user-" + u + "-req-" + r, new Work(ram, comp), new Time(userTime), userLoc));

                // Next request scheduled after think time (exponential think interval with mean Z)
                double think = -Math.log(Math.max(1e-9, rng.nextDouble())) * userThinkTimeSeconds;
                userTime += think;
            }
        }

        // Sort chronologically by arrival time
        trace.sort(Comparator.comparingDouble(req -> req.simTime.time));
        return trace;
    }

    /**
     * Deep-copies a pre-generated trace to ensure absolute isolation between benchmark runs.
     */
    public static ArrayList<Request> cloneTrace(List<Request> original) {
        ArrayList<Request> copy = new ArrayList<>(original.size());
        for (Request r : original) {
            Work w = new Work(r.unit.ram, r.unit.complexity);
            copy.add(new Request(r.query, w, new Time(r.simTime.time), r.clientLocation));
        }
        return copy;
    }

    private static TransactionMix sampleMix(List<TransactionMix> mix, Random rng) {
        if (mix == null || mix.isEmpty()) return STANDARD_ENTERPRISE_MIX.get(0);
        double p = rng.nextDouble();
        double cum = 0.0;
        for (TransactionMix t : mix) {
            cum += t.probability;
            if (p <= cum) return t;
        }
        return mix.get(mix.size() - 1);
    }

    private static Location sampleLocation(Map<Location, Double> geo, Random rng) {
        if (geo == null || geo.isEmpty()) return Location.MUMBAI;
        double p = rng.nextDouble();
        double cum = 0.0;
        for (Map.Entry<Location, Double> e : geo.entrySet()) {
            cum += e.getValue();
            if (p <= cum) return e.getKey();
        }
        return Location.MUMBAI;
    }
}
