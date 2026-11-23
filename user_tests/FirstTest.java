package user_tests;

import submission.*;
import java.util.*;

/**
 * Reference example: one tiny scenario whose answer you can work out by hand, then checked.
 *
 * Compile and run from the repo root:
 *   javac -d out -cp "lib/*:lib/javafx/*:lib/jmh/*" $(find submission -name "*.java") user_tests/*.java
 *   java -cp "out:lib/*:lib/jmh/*" user_tests.FirstTest
 */
public class FirstTest {
    static int passed = 0, failed = 0;

    // Arrange: 1 server, 1 core at 1000 MHz. Each request needs 100 megacycles -> 0.1 s of work.
    // Two requests arrive together at t = 0, so the second must wait for the first.
    // Expected latency: network + 0.1 s for the first, network + 0.2 s for the second.
    static void twoRequestsQueueOnOneCore() {
        Server server = new Server("only", Location.MUMBAI, Specs.standard(1024, 1000, 1), 10);
        LoadBalancer lb = new LoadBalancer(new ArrayList<>(List.of(server)), new RoundRobinAlgorithm());
        // Same-city traffic still pays 0.5 ms each way, so ask the model instead of assuming zero
        double network = 2 * lb.oneWayLatencySeconds(Location.MUMBAI, server);

        Work work = new Work(10, 100); // 10 MB RAM, 100 megacycles
        Request first = new Request("a", work, new Time(0.0));
        Request second = new Request("b", work, new Time(0.0));

        // Act
        Simulation sim = new Simulation(lb, new ArrayList<>(List.of(first, second)));
        sim.run();

        // Assert
        check("both requests completed", sim.getStats().totalCompleted == 2);
        check("first: network + 0.1 s of CPU", near(first.getTotalLatency(), network + 0.1));
        check("second: waited 0.1 s, then 0.1 s of CPU", near(second.getTotalLatency(), network + 0.2));
    }

    static boolean near(double actual, double expected) {
        return Math.abs(actual - expected) < 1e-9;
    }

    static void check(String name, boolean ok) {
        if (ok) passed++; else failed++;
        System.out.println((ok ? "PASS  " : "FAIL  ") + name);
    }

    public static void main(String[] args) {
        twoRequestsQueueOnOneCore();
        System.out.printf("%d passed, %d failed%n", passed, failed);
        if (failed > 0) System.exit(1); // non-zero exit so scripts/CI notice failures
    }
}
