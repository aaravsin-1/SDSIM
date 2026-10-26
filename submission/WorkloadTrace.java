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

    // Nominal reference enterprise microservice transaction mixture (50% Read, 30% CRUD, 20% Write)
    public static final List<TransactionMix> STANDARD_ENTERPRISE_MIX = List.of(
            new TransactionMix("Fast Cached Read (e.g. Session / Token)", 0.50, 6.0, 16.0),
            new TransactionMix("Standard CRUD (e.g. Account Query / Balance)", 0.30, 14.0, 32.0),
            new TransactionMix("Heavy Transactional Write (e.g. Settlement / Audit)", 0.20, 28.0, 64.0)
    );

    // Authoritative measured enterprise microservice transaction mixture (50% Read, 30% CRUD, 20% Write)
    // Derived from physical JMH and HotSpot steady-state profiling:
    //   Fast Read: 1.627 ms -> 5.69 RC-MC
    //   Standard CRUD: 4.279 ms -> 14.98 RC-MC
    //   Heavy Write: 8.280 ms -> 28.98 RC-MC
    // Weighted mean demand: D_bar = 0.50(5.69) + 0.30(14.98) + 0.20(28.98) = 13.135 RC-MC/req
    public static final List<TransactionMix> CANONICAL_MEASURED_MIX = List.of(
            new TransactionMix("Canonical Fast Read (Token Auth & Bitmask)", 0.50, 5.69, 16.0),
            new TransactionMix("Canonical Standard CRUD (Buffer Sort & Project)", 0.30, 14.98, 32.0),
            new TransactionMix("Canonical Heavy Write (SHA-256 Audit Trail)", 0.20, 28.98, 64.0)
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
     * Models an interactive closed-loop user session.
     * Workload demands and think times are pre-generated from the random seed to guarantee repeatability.
     * However, the next arrival timestamp depends strictly on the completion timestamp of the prior request:
     *   t_next = t_completed + thinkTime.
     */
    public static class ClosedUserSession {
        public final int userId;
        public final double thinkTimeSeconds;
        public final boolean exponentialThink;
        public final Location userLocation;
        public final List<Work> preGeneratedWorkloads;
        public final List<Double> preGeneratedThinkTimes;
        private int currentRequestIndex = 0;

        public ClosedUserSession(int userId, double thinkTimeSeconds, boolean exponentialThink, Location userLocation,
                                 int totalRequests, List<TransactionMix> mix, Random rng) {
            this.userId = userId;
            this.thinkTimeSeconds = thinkTimeSeconds;
            this.exponentialThink = exponentialThink;
            this.userLocation = userLocation;
            this.preGeneratedWorkloads = new ArrayList<>(totalRequests);
            this.preGeneratedThinkTimes = new ArrayList<>(totalRequests);

            for (int i = 0; i < totalRequests; i++) {
                TransactionMix t = sampleMix(mix, rng);
                double comp = Math.max(0.01, t.complexityMegacycles * Math.max(0.1, 1.0 + rng.nextGaussian() * 0.15));
                double ram = Math.max(1.0, t.ramMb * Math.max(0.1, 1.0 + rng.nextGaussian() * 0.15));
                preGeneratedWorkloads.add(new Work(ram, comp));
                double think = exponentialThink
                        ? -Math.log(Math.max(1e-9, rng.nextDouble())) * thinkTimeSeconds
                        : thinkTimeSeconds;
                preGeneratedThinkTimes.add(think);
            }
        }

        public ClosedUserSession(int userId, double thinkTimeSeconds, Location userLocation,
                                 int totalRequests, List<TransactionMix> mix, Random rng) {
            this(userId, thinkTimeSeconds, true, userLocation, totalRequests, mix, rng);
        }

        public boolean hasMoreRequests() {
            return currentRequestIndex < preGeneratedWorkloads.size();
        }

        public Request nextRequest(double arrivalTimestamp) {
            if (!hasMoreRequests()) return null;
            Work w = preGeneratedWorkloads.get(currentRequestIndex);
            // Fresh Work copy so re-running the session never shares mutable state with an earlier run
            Request req = new Request("user-" + userId + "-req-" + currentRequestIndex, new Work(w.ram, w.complexity),
                    new Time(arrivalTimestamp), userLocation);
            req.sessionUserId = userId;
            currentRequestIndex++;
            return req;
        }

        public double getThinkTimeForLastRequest() {
            int idx = Math.max(0, currentRequestIndex - 1);
            return preGeneratedThinkTimes.get(idx);
        }

        /** Rewinds the session so the same pre-generated workload can be replayed. */
        public void reset() {
            currentRequestIndex = 0;
        }

        public int getCurrentRequestIndex() {
            return currentRequestIndex;
        }

        public int getTotalRequests() {
            return preGeneratedWorkloads.size();
        }
    }

    /**
     * Creates an active closed-loop user population of N users.
     */
    public static List<ClosedUserSession> createClosedUserPopulation(int concurrentUsers, double userThinkTimeSeconds,
                                                                     boolean exponentialThink,
                                                                     int requestsPerUser,
                                                                     List<TransactionMix> mix,
                                                                     Map<Location, Double> geoDistribution,
                                                                     long seed) {
        Random rng = new Random(seed);
        List<ClosedUserSession> sessions = new ArrayList<>(concurrentUsers);
        for (int u = 0; u < concurrentUsers; u++) {
            Location loc = sampleLocation(geoDistribution, rng);
            sessions.add(new ClosedUserSession(u, userThinkTimeSeconds, exponentialThink, loc, requestsPerUser, mix, rng));
        }
        return sessions;
    }

    public static List<ClosedUserSession> createClosedUserPopulation(int concurrentUsers, double userThinkTimeSeconds,
                                                                     int requestsPerUser,
                                                                     List<TransactionMix> mix,
                                                                     Map<Location, Double> geoDistribution,
                                                                     long seed) {
        return createClosedUserPopulation(concurrentUsers, userThinkTimeSeconds, true, requestsPerUser, mix, geoDistribution, seed);
    }

    /**
     * Generates a pre-computed Closed Workload trace for N concurrent active users.
     * Legacy helper for static batching tests.
     */
    public static ArrayList<Request> generateClosedTrace(int concurrentUsers, double userThinkTimeSeconds,
                                                         int requestsPerUser,
                                                         List<TransactionMix> mix,
                                                         Map<Location, Double> geoDistribution,
                                                         long seed) {
        Random rng = new Random(seed);
        int totalRequests = concurrentUsers * requestsPerUser;
        ArrayList<Request> trace = new ArrayList<>(totalRequests);

        for (int u = 0; u < concurrentUsers; u++) {
            Location userLoc = sampleLocation(geoDistribution, rng);
            double userTime = rng.nextDouble() * userThinkTimeSeconds;

            for (int r = 0; r < requestsPerUser; r++) {
                TransactionMix t = sampleMix(mix, rng);
                double comp = Math.max(2.0, t.complexityMegacycles * (1.0 + rng.nextGaussian() * 0.15));
                double ram = Math.max(8.0, t.ramMb * (1.0 + rng.nextGaussian() * 0.15));

                trace.add(new Request("user-" + u + "-req-" + r, new Work(ram, comp), new Time(userTime), userLoc));
                double think = -Math.log(Math.max(1e-9, rng.nextDouble())) * userThinkTimeSeconds;
                userTime += think;
            }
        }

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

    public static Work sampleWork(List<TransactionMix> mix, Random rng) {
        TransactionMix t = sampleMix(mix, rng);
        double comp = Math.max(0.01, t.complexityMegacycles * Math.max(0.1, 1.0 + rng.nextGaussian() * 0.15));
        double ram = Math.max(1.0, t.ramMb * Math.max(0.1, 1.0 + rng.nextGaussian() * 0.15));
        return new Work(ram, comp);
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
        // Iterate in enum order: Map.of / HashMap iteration order varies between JVM runs,
        // which would otherwise make the same seed produce different traces.
        List<Map.Entry<Location, Double>> entries = new ArrayList<>(geo.entrySet());
        entries.sort(Comparator.comparingInt(e -> e.getKey().ordinal()));
        double p = rng.nextDouble();
        double cum = 0.0;
        for (Map.Entry<Location, Double> e : entries) {
            cum += e.getValue();
            if (p <= cum) return e.getKey();
        }
        return entries.get(entries.size() - 1).getKey();
    }
}
