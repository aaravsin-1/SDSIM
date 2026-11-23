package submission;

import java.util.ArrayList;
import java.util.Random;

/**
 * Generates synthetic and benchmark request workloads with configurable
 * arrival patterns (bursts, uniform streams, Poisson processes) and client locations.
 */
public class RequestHelper {
    public Work W;
    public int numb;
    public Time t;
    public String type = "uniform";
    public Location defaultLocation = Location.MUMBAI;
    public ArrayList<Request> RequestList;//!dev notes a person shouldnt have access to any of these and the variables should be private so they are internally managed

    public RequestHelper(Work work, int numberOfRequests, Time time) {
        this.W = work != null ? work : new Work(10.0, 50.0);
        this.numb = numberOfRequests;
        this.t = time != null ? time : Time.zero();
        this.RequestList = new ArrayList<>();
    }

    public RequestHelper(Work work, int numberOfRequests, Time time, Location location) {
        this(work, numberOfRequests, time);
        this.defaultLocation = location;
    }

    /**
     * Creates the configured list of requests arriving at the specified time.
     */
    public ArrayList<Request> createRequests() {
        RequestList.clear();
        for (int i = 1; i <= numb; i++) {
            Work workCopy = new Work(W.ram, W.complexity);
            Request r = new Request("Query-" + i, workCopy, new Time(t.time), defaultLocation);
            RequestList.add(r);
        }
        return RequestList;
    }

    /**
     * Generates a burst of requests arriving simultaneously.
     */
    public static ArrayList<Request> createBurst(Work work, int count, double arrivalTime, Location location) {
        RequestHelper rh = new RequestHelper(work, count, new Time(arrivalTime), location);
        return rh.createRequests();
    }

    /**
     * Generates requests spaced uniformly across an interval.
     */
    public static ArrayList<Request> createUniformStream(Work work, int count, double startTime, double intervalSec, Location location) {
        ArrayList<Request> requests = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            double arrival = startTime + (i * intervalSec);
            Work workCopy = new Work(work.ram, work.complexity);
            requests.add(new Request("Req-Stream-" + (i + 1), workCopy, new Time(arrival), location));
        }
        return requests;
    }

    /**
     * Generates requests following a Poisson arrival process.
     */
    public static ArrayList<Request> createPoissonStream(Work work, int count, double lambdaRate, Location location, long seed) {
        Random rand = new Random(seed);
        ArrayList<Request> requests = new ArrayList<>(count);
        double currentArrival = 0.0;
        for (int i = 0; i < count; i++) {
            // Exponential inter-arrival time: -ln(U) / lambda
            double interArrival = -Math.log(1.0 - rand.nextDouble()) / lambdaRate;
            currentArrival += interArrival;
            Work workCopy = new Work(work.ram, work.complexity);
            requests.add(new Request("Req-Poisson-" + (i + 1), workCopy, new Time(currentArrival), location));
        }
        return requests;
    }

    /**
     * Generates a diverse benchmark workload with requests originating from different cities.
     */
    public static ArrayList<Request> createMultiRegionBenchmarkWorkload(int totalRequests) {
        ArrayList<Request> list = new ArrayList<>(totalRequests);
        Location[] clientOrigins = {
            Location.MUMBAI, Location.DELHI, Location.BENGALURU, Location.HYDERABAD, Location.CHENNAI
        };
        Random rand = new Random(42);

        for (int i = 1; i <= totalRequests; i++) {
            Location loc = clientOrigins[rand.nextInt(clientOrigins.length)];
            double ram = 10.0 + rand.nextInt(30); // 10MB to 40MB
            double complexity = 50.0 + rand.nextInt(200); // 50 to 250 units
            double arrivalTime = (i / 100.0) + (rand.nextDouble() * 0.01);

            Work work = new Work(ram, complexity);
            list.add(new Request("BenchReq-" + i, work, new Time(arrivalTime), loc));
        }
        return list;
    }
}
