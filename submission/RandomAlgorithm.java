package submission;

import java.util.List;
import java.util.Random;

/**
 * Random load balancing algorithm for benchmark baseline comparisons.
 */
public class RandomAlgorithm implements LoadBalancingAlgorithm {
    private final Random random;

    public RandomAlgorithm(long seed) {
        this.random = new Random(seed);
    }

    public RandomAlgorithm() {
        this(System.currentTimeMillis());
    }

    @Override
    public String getName() {
        return "Random (Baseline)";
    }

    @Override
    public Server selectServer(Request request, List<Server> servers, double currentTime) {
        if (servers == null || servers.isEmpty()) return null;
        return servers.get(random.nextInt(servers.size()));
    }
}
