package submission;

import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Standard sequential Round Robin load balancing algorithm.
 */
public class RoundRobinAlgorithm implements LoadBalancingAlgorithm {
    private final AtomicInteger index = new AtomicInteger(0);

    @Override
    public String getName() {
        return "Round Robin";
    }

    @Override
    public Server selectServer(Request request, List<Server> servers, double currentTime) {
        if (servers == null || servers.isEmpty()) return null;

        int size = servers.size();
        int startIndex = Math.abs(index.getAndIncrement() % size);

        // Try to find a healthy server starting from startIndex
        for (int i = 0; i < size; i++) {
            Server candidate = servers.get((startIndex + i) % size);
            if (candidate.canAccept(request)) {
                return candidate;
            }
        }

        // Fallback to candidate at startIndex even if overloaded
        return servers.get(startIndex);
    }

    @Override
    public void reset() {
        index.set(0);
    }
}
