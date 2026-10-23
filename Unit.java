import java.util.*;

public class Unit {
    public static void main(String[] args) {
        Main main = new Main();

        // Call main.schedule(...) here
        //you dont manually create servers nor do you manually create requests you would use the server helper and request helper

        //we need a way in SPecs to define normal CPU specs and Normal Ram pecs and then create Sepcs enums to easy setup

        CPU C1 = new CPU(3500,32);//3500 hrtz - 3.5 giga hertz?
        RAM R1 = new RAM(12000);//12 GB

        SPECS S1 = new SPECS(R1,C1);

        //now use Serverhelper to create servers with these specs

        Server S = new Server(S1);
        //in real testing this would be a list of servers created based on user

        Work W = new Work(20, 50);//!this is another thing how we setup how much ram a request takes and how much complexity(which affects its duration takes)
        //for this duration = 200/3500 = 0.057 


        //now we would use a request helper to setup many requests which use the above defined Work
        //it would allow us to do {nukmber of requests at this much time}
        Request Req1 = new Request("query", W, new Time(1));
        Request Req2 = new Request("query", W, new Time(1.5));
        Request Req3 = new Request("query", W, new Time(2));
        Request Req4 = new Request("query", W, new Time(2));

        RequestHelper RH = new RequestHelper(W, 100, new Time(1));
        ArrayList<Request> RequestList = RH.createRequests();

        RequestHelper RH2 = new RequestHelper(W, 100, new Time(1.4));
        RequestList.addAll(RH2.createRequests());
        RequestHelper RH3 = new RequestHelper(W, 100, new Time(3));
        RequestList.addAll(RH3.createRequests());

        Simulation Sim = new Simulation(
            4, 
            new ArrayList<>(List.of(S)),
            RequestList);
        
        Sim.run();



    }
}