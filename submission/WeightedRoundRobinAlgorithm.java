package submission;

import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Weighted Round Robin load balancing algorithm.
 * Allocates requests proportionally based on server CPU core capacity and clock speed.
 */
public class WeightedRoundRobinAlgorithm implements LoadBalancingAlgorithm {
    private final AtomicInteger currentWeight = new AtomicInteger(0);
    private int currentIndex = -1;

    @Override
    public String getName() {
        return "Weighted Round Robin";
    }

    private int getWeight(Server s) {
        // Compute relative weight based on cores and clock speed
        return Math.max(1, (int) (s.n_cores * (s.clock_speed / 1000.0)));
    }

    private int getMaxWeight(List<Server> servers) {
        int max = 0;
        for (Server s : servers) {
            max = Math.max(max, getWeight(s));
        }
        return max;
    }

    private int gcd(int a, int b) {
        return (b == 0) ? a : gcd(b, a % b);
    }

    private int getGcdWeight(List<Server> servers) {
        int res = 0;
        for (Server s : servers) {
            res = gcd(res, getWeight(s));
        }
        return Math.max(1, res);
    }

    @Override
    public synchronized Server selectServer(Request request, List<Server> servers, double currentTime) {
        if (servers == null || servers.isEmpty()) return null;

        int n = servers.size();
        int maxW = getMaxWeight(servers);
        int gcdW = getGcdWeight(servers);

        for (int attempts = 0; attempts < n * maxW; attempts++) {
            currentIndex = (currentIndex + 1) % n;
            if (currentIndex == 0) {
                int w = currentWeight.addAndGet(-gcdW);
                if (w <= 0) {
                    currentWeight.set(maxW);
                    if (maxW == 0) return servers.get(0);
                }
            }

            Server candidate = servers.get(currentIndex);
            if (getWeight(candidate) >= currentWeight.get() && candidate.canAccept(request)) {
                return candidate;
            }
        }

        return servers.get(0);
    }

    @Override
    public synchronized void reset() {
        currentIndex = -1;
        currentWeight.set(0);
    }
}
