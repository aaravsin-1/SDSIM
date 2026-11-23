package submission.examples;

import submission.*;
import java.util.*;
public class aarav_sim {
    public static void main(String args[])//? should add args for stuff like no parallelization ,etc maybe
    {
        Specs ServerSpecs = Specs.entryTier();//we didnt use new here shoudl we have if so how--reading the code realised its handled by standard inside this class implementation
        //* */ dev note:we need to design this class better have a variable for number of cores as well (maybe)
        //create new server with these specs:
        Server WebServer = new Server("BasicWebServer",Location.MUMBAI, ServerSpecs, 1000);//! dev: whats a queue limit? is this normaly defined for real servers if so what are some real values for it 

        ArrayList<Server> servers = new ArrayList<>();
        servers.add(WebServer);
        
        //define a workload
        Work smallWork = new Work(15, 60);//*is this good design - Ram and complexity? > NTK -> RCMC - complexity unit properly
        ArrayList<Request> requests = new ArrayList<>();
        requests.add(new Request("General",smallWork,new Time(0.1)));//*defining time by ourselves ...  --request helper streams is good

        Work additionalWork = new Work(30, 120);//? is there any relation between ram and complexity we should know abt
        RequestHelper helper = new RequestHelper(additionalWork, 2000, new Time(0.5));//burst of work at 0.5 seconds due to maybe lets say bot scrapers

        requests.addAll(helper.createRequests());//we can also create streams from helper

        LoadBalancer lb = new LoadBalancer(servers,new RoundRobinAlgorithm());//algo list
        //then an optional network latency module
        lb.setNetworkLatencyModel(LoadBalancer.NetworkLatencyModel.CALIBRATED_RTT);//*dev notes: study this what all we added for net latency

        //*START SIM */
        Simulation sim = new Simulation(lb, requests);
        sim.run();//runs and also prints

        SimulationStats stats = sim.getStats();
        // System.out.println("--- SCRIPT SUMMARY ---");
        // System.out.printf("Total Requests Processed: %d%n", stats.totalCompleted);
        // System.out.printf("Virtual Simulation Time : %.4f seconds%n", stats.totalSimTimeSeconds);
        // System.out.printf("Median Latency (P50)    : %.4f seconds%n", stats.p50Latency);
        // System.out.printf("Tail Latency (P99)      : %.4f seconds%n", stats.p99Latency);

        
        //*compiling running script commands:
        //* javac -d bin -cp "bin:lib/*" -sourcepath . submission/examples/aarav_sim.java
        //* java -cp "bin:lib/*"  submission.examples.aarav_sim

    }
}
    
    
