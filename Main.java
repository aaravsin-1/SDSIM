/*
Our main goal is to be an accurate simulation / simulation platform
first to build an actual simulator for requests
- functionality to be able to benchmark normal load balancing algorithms 
- and then actually building a load balancer which is not only multi threaded but follows the parallex philisophy taking inspiration from hpx

then we can provide extra functionality to allow people to create better simulations with a graphical interface 
so they can work even more on better load balancing algorithms woth real server traffic , etc.


allow people to make an easy config file to setup servers and then simpl simulate request from all over the world and test out different algorithms

*/

import java.util.*;
enum Location
{
    MUMBAI(19.0760, 72.8777),
    DELHI(28.6139, 77.2090),
    BENGALURU(12.9716, 77.5946);

    double latitude;
    double longitude;
    Location(double l1,double l2)
    {
        latitude = l1;
        longitude = l2;
    }

}
class Resolution
{
    String res;
    Resolution(String r)
    {
        res = r;
    }
    double getRes()
    {
        double resolution = 0.000000001;;
        switch(res)
        {
            case "NS":
                resolution =  0.000000001;
            break;
            case "S":
                resolution = 1;
            break;
            case "MS":
                resolution = 0.001;
            break;
            case "US":
                resolution = 0.000001;
            break;
            default:
                return 0.000000001;
        }
        return resolution;
    }
}
class Time
{
    //The discerete event simulator to time events
    //the simulation starts sending requests at a specific time upon whoch the server handles this and adds to the global simulation time
    double time;
    //propogation dealy also when we get locations
    //should allow us to maybe manage memorty - 10,000 requests at one time dont hold 10,000 different variables in mnemroy but a simple each hold a refernce to the same time object thus savung memory , also as time passes the time objects are also deleted to reclaim memory

    Time(double time)
    {
        this.time = time;
    } 
    // double convertTime(Time Time)
    // {
        
    //     return t;
    // }
}
class Simulation
{
    int start;
    int stop;
    double res;
    Time current_time;
    
    //GET THE LIST OF SERVERS FROM SERVER HELPER , GET THE REQUESTS FROM REQUEST HELPER WHICH CONTAINS THE LIST OF SERVERS AND REQUEST
    //then use the list to create servers and run simulation
    ArrayList<Server> ServerList;
    ArrayList<Request> RequestList = new ArrayList<>();
    TreeMap<Double, List<Request>> scheduledRequests = new TreeMap<>();
           Request request;
    Simulation(int stop,ArrayList<Server> ServerList,ArrayList<Request> RequestList)
    {
        this.start = 0;
        this.stop = stop;
        current_time = new Time(start);
        this.RequestList = RequestList;
        this.ServerList = ServerList;
    }  
    void update_time(Time processing_time)
    {
        current_time.time+=processing_time.time;
    }
    void init()//add to DES treemap
    {
        for(Request r:RequestList)
        {
            double time = r.simTime.time;
            scheduledRequests
                .computeIfAbsent(time, t -> new ArrayList<>())
                .add(r);
        }
    }
    void runBatch(Server S)//One batch at one second
    {
        //added requests to the tree map now:
        Map.Entry<Double, List<Request>> next = scheduledRequests.pollFirstEntry();//removes first entry and retunrs it

            if(next!=null)
            {
                double event_time = next.getKey();//not used just is for keeping time order
                List<Request> batch = next.getValue();

                current_time.time = Math.max(current_time.time, event_time);

                //now we have all the requests as a batch which occur at the same time 
                //i need a simple function which class the server and the server should handle these as per their cores and stuff
                //a server should know by their application that they have this many cores and thus can do that ... so we 
                //will add that as big function to Server -> get the {batch,currentTime}, work on cores and return {additional_time} to be added to sim global time
                 
                double process_time = S.schedule(batch);
                current_time.time+=process_time;//add the processing time to the current time 
            }
        
    }
    int run()
    {
        init();
        Server S1 = ServerList.get(0);
        
        //run everything that needs to run at second 1, run everything that needs to run at second 1+res
        while (!scheduledRequests.isEmpty()) //needs improvement
        {
            //allow server to get a request
            //basically run a command so that a request is sent to the server and it processes it
            //we need to make a decision will this be controlled by main if so then the simulation class needs all details of servers and requests
            //or we make it simple and static where we run the code here only of main and in main we just run simulation
            //personally best design is we keep it dynamic it gets details from the main code and just runs based on number of servers, load balancing algo, and thus requests
            
            //!the simulation sees the current time and sends all requests to the server with the same simTime as currentTime
                 
            //use the servers from serverlist 
            //for now a simple algorthm where a reqest is sent to first server only
            // current_time.time = (double)i;
            // for(Request R: RequestList)
            // {
            //     //maybe we can have an instant look up instead by creating a map of the requests who all have a time 1,2,3...
            //     //we need a priority queue? like sort based on times? is that the best datastructure
            // }
            
            //actually for a disceret event simulator a tree map would be better
            /*
            - dev notes for simulator ideas
            - from a simple array list(initial thought)
            - to a priority queue 
            - to an arraylist of array list
            - to a tree map after looking more into data structures
            
            */
           
           //function:runNextBatch() - runs one batch of all scheduled requests and adds time
           runBatch(S1);
        

            

        }

        this.end();
        return 0;
    }
    void end()
    {
        System.out.println("elapsed time:"+current_time.time);
        //end simultion
    }
}

class Work
{
    //every request to be as accurate as possible for simulation 
    //for now a request is assigned a random amount of work
    //and the server based on the random amount of work takes that much time(discrete time) to solve that query and this time we haver to track
    //for simulation purposes

    //! the design needs more improvement for knowing how much ram a request takes and more importantly how do we define complexity of a request

    double ram;//20 mb
    double complexity;//divide by clock speed to get a duration
    int status=0;
    Work(double ram, double complexity)
    {
        this.ram = ram;
        this.complexity = complexity;
    }
    void fail()
    {
        //the request that gets this -  
        status = -1;
    }

}
class Network{
    //IP addresses if required
}
class RequestHelper
{
    //user just needs to mention number of requests and we handle it automatically
    //Workflow:
    /*
    1)create a type of request object 
    2)select number of requests of that object
    3)select how to send those request and at what time, concurrently,iteratively,etc
    
    next in simulation script:
    select the server/servers they must go to using the server helper

    */
   Work W;
   int numb;
   Time t;
   String type;
   ArrayList<Request> RequestList ;
   RequestHelper(Work Work, int number_of_requests, Time time)//add type to polay around with time like concurrent, simulataneous later on
   {
        this.W = Work;
        this.numb = number_of_requests;
        this.t = time;
        RequestList = new ArrayList<>();
   }
   ArrayList<Request> createRequests()
   {
       for(int i = 0;i<numb;i++)
        {
            Request R = new Request("Hi", W, t);
            RequestList.add(R);
        }
        return RequestList;
   }  
   
}
class Request
{
    //define atributes of a request
    //later on should take any type T so qury can be anything and also make it more relaistic so we can have a whole class as a type like http request...
    // only a server should be able to call process and that should add time to the simulator
    int rid;
    int done;
    String query;
    Location l;
    static int n_request= 0;
    Time processing_time;
    Time simTime;
    Work unit;
    Request(String q,Work w,Time simTime)//a request knows how much work as a unit it requires from the server
    //a request is assigned to come at a specific time
    {
        n_request++;
        rid = n_request;
        done = 0;
        this.query = q;
        this.unit = w;
        this.simTime = simTime;
        //processing time
    }
    void process(Simulation S)
    {
        //add time to the global simulator, can we basically access that simulator time 
        //basially time should be accessible from evrywhere that way we dont have to pass it'
        //is that possible or do i add time to every request - 
        //time should be an object of clock basically and then we use resolution easily - 

        S.update_time(processing_time);
        this.done = 1;

    }

    boolean check_done()
    {
        if(this.done == 1)
        {
            return true;
        }
        else
        {
            return false;
        }
    }
    //for now a request is simple but we need to give it destination location like latitude and longitude which will be set by the lodad balance

}
class RAM
{
    //incase we need to later on simulate ram speeds and ram amount;
    double ram;
    double speed;
    RAM(double ram)
    {
        this.ram = ram;
    }
}
class CPU
{
    //cpu speed - clock speed, cpu cores 
    double clockspeed;
    int cores;
    CPU(double cs,int c)
    {
        this.clockspeed = cs;
        this.cores = c;
    }
}
class SPECS
{
    //a server can have many different specifications and this allows us to wrap them up  in a class for easy access
    RAM Ram;
    CPU Cpu;
    SPECS(RAM R, CPU C)
    {
        this.Ram = R;
        this.Cpu = C;
    }

}
class ServerHelper
{
    //user just need to mention number of servers and we handle it easily
    
}
class Server
{
    //define attributes of a server
    Location L;
    SPECS S;
    int sid;
    static int n_server =0;
    ArrayList<Request> requests;
    String status="";
    double avalaible_ram ;
    double clock_speed ;
    int n_cores ;
    Server(SPECS S)
    {
        avalaible_ram = S.Ram.ram;
        clock_speed = S.Cpu.clockspeed;
        n_cores = S.Cpu.cores;
        n_server++;
        sid = n_server;
        requests = new ArrayList<>();
        // this.L = L;
        // this.S = S;
        if (n_cores <= 0) 
        {
            throw new IllegalStateException("Number of cores must be positive");
        }
        this.S = S;
    }
    void add(Request r)
    {
        requests.add(r);
    }
    void process(int rid,Simulation Sim)
    {
        //see the number of cores it has and multithread the request in parallel
        //so if 4 cores we can do 4 requests at a time -- see how well we can simulate ram usage and cpu usage
        int cores = S.Cpu.cores;
        for(int i = 0;i<requests.size();i+=cores)
        {
            for(int j = 0;j<cores;j++)
            {
                if(j+i<requests.size())
                {
                    Request r = requests.get(j+i);
                    r.process(Sim);
                }
            }
        }
    
    } 

    double schedule(List<Request> Batch)
    {
        //see the number of cores
        //this is all work coming at one period of time so first spread over cores
        int n_request = Batch.size(); 
        double processing_time = 0;
        //two types of schedules - based on synchronisation tyupe one - max of processing time of each work for 4 cores
        //2nd would be like min of first 4
        //like cpu scheduling algo i need to run
        if(n_request>n_cores)
        {
            //add all requests to a queue like a real cpu scheduler
            //buut technically we can just iterate through the batch

            //calculate all the duration first of this batch:
            double durations[] = new double[n_request];
            for(int i = 0;i<n_request;i++)
            {
                durations[i] = doWork(Batch.get(i).unit);
            }

            //now we have a list of durations , a simple order of them and the number of tasks that can happen at one time
            int k = n_cores;
            ArrayList<Double> cores_working = new ArrayList<>();
            for(int i = 0;i<n_cores;i++)
                {
                    cores_working.add(durations[i]);
                }
            while(k<n_request)
            {
                //find minimum of first n_cores duration
                int pos = 0;
                double min=cores_working.get(0);
                for(int i = 0;i<n_cores;i++)
                {
                    double curr_durr = cores_working.get(i);
                    if(curr_durr<min)
                    {
                        min = curr_durr;
                        pos = i;
                    }
                }
                processing_time+=min;
                //update times of first n_cores
                for (int i = 0; i < cores_working.size(); i++) 
                {
                    cores_working.set(i, cores_working.get(i) - min);
                }
                //add the next duration at n_cores till n_request-1 at the position of min
                cores_working.set(pos, durations[k]);
                //now repeat again
                k++;
            }
            double maxRemaining = 0;
            for (double remaining : cores_working) {
                maxRemaining = Math.max(maxRemaining, remaining);
            }
            processing_time += maxRemaining;
        }
        else
        {
            //run do work on all requests 
            double max = 0;
            for(Request R:Batch)
            {
                double duration = doWork(R.unit);
                if(duration>max)
                {
                    max = duration;
                }
            }

            //return processing time = max time of all these request
            processing_time = max;
        }

        return processing_time;
    }
    double doWork(Work w)
    {
        //dependinf on the work it takes time+resources, resources in the amount of ram
        //the duration is dependant on cpu speed;we arent using ram speed right now for anything since its not valuable info
        //more the cores more work at the same time but this is only for 1 unit of work so cores would be external logic
        double duration = 0;
        if(status.equals("ram overload"))
        {
            //is there a random probablity the qury woulad fail or definitely it would fail?
            w.fail();

        }
        avalaible_ram -= w.ram;
        if(avalaible_ram<=0)
        {
            System.out.println("Server overloaded");
            //queries should start failing 
            status = "Ram overload";
            //not an exception just for incomign queries to start failing we need to poll
        }
        else{
            status = "OK";
        }
        //as a query is done its memory is relased so ram is added back
        
        duration = w.complexity/clock_speed;
        //increase simulation time by duration for this process to be done
        //excpetion in case clock speed not set by user or any problem
 
        avalaible_ram+=w.ram;//after work done
        w.status = 1;//complete no issues
        return duration;

    }
    void send(Request R)
    {
        n_cores--;//!but we arent really sending the queries at the same time we would need to somehow simulate multithgreading also to be able to actually send the request at the same time or basically use the event time to say ok this arrived at one point in time
        if(n_cores == 0)
        {
            //wait 
        }
        else{

            doWork(R.unit);
        }
        n_cores++;
    }
    int backlog()
    {
        return requests.size();
    }
    
}
class LoadBalancer
{
    //takes a request and routes it to a server
    //it needs to know how many servers and incoming requests sent from main to it
    //needs to be multi threaded we will follow the parallex philosphy
    //! a load balancer would use server ids to send request to specific servers automaticaly
}

public class Main
{
    static String formatQuery(String s,int n)
    {
        //take a string and ....
        String temp = "";
        for(int i = 0;i<n-3 && i<s.length();i++)
        {
            temp+=s.charAt(i);
        }
        if(s.length()>=n)
        {
            temp+=".".repeat(3);
        }
        return temp;
    }
    static Scanner s1 = new Scanner(System.in);
    public static void main(String args[])
    {
        // //allow reading config from a specified text/json file - config.json
        // Queue<Request> MessageQueue = new ArrayDeque<>();
        // String message="";
        // System.out.println("Input your message requests and input <stop> to stop:");
        // ArrayList<Request> temp_check = new ArrayList<>();
        // while(!message.equals("stop"))
        // {
        //     message = s1.nextLine();
        //     if(message.equals("stop"))
        //     {
        //         break;
        //     }
            
        //     //!Request r = new Request(message);
            
        //     //!temp_check.add(r);
        //     //!MessageQueue.add(r);


        //     //add a bunch of requests to the message queue
        // }

        // //we need a discrete simulation of the server processing these requests
        // //we will create a offiial disceret event simulator clock but for now lets do a for loop
        // Server S1 = new Server();
        // while(!MessageQueue.isEmpty())
        // {
        //     S1.add(MessageQueue.poll());
        // }
        
        // int n_req = S1.backlog();
        // int done = 0;
        // System.out.println("##############PROCESSING###############");
        // for(int i = 1;i<=n_req;i++)
        // {
        //     //!S1.process(i);
        //     done++;
        //     System.out.println("processed:"+done+"/"+n_req);
        // }
        // System.out.println("Confirming each request was processed:");
        // System.out.printf("%-6s %-24s %-6s %n",
        //         "ID","Query","Status"
        //     );
        // for(Request r:temp_check)
        // {
        //     String status = "";
        //     if(r.done==1)
        //     {
        //         status += "done";
        //     }
        //     else{
        //         status += "failed";
        //     }
        //     // System.out.println("Request ID      Request Message     Request Status");
        //     // {
        //     //     //i need a io manipulator to make sure that the table is printed perfectly
        //     //     System.out.println(r.rid+"      "+r.query +"      "+r.done);
        //     // }

            
        //     System.out.printf("%-6s %-24s %-6s %n",
        //         r.rid,formatQuery(r.query,24),status
        //     );
        // }

    }
}


/*
*IO manipulators in java
C++	Java equivalent	Purpose
setw(15)	%15s	Set minimum field width
left	    %-15s	Left-align text
right	    %15s	Right-align text
setprecision(2)	%.2f	Two decimal places
fixed	    %f	    Fixed-point decimal formatting
setfill('-')	    String.repeat()	Repeat a character for separators

*defining enums in java instead of classes

!i need to work on the time portion each request should be assigned a specific time and thats what controls requests arrivign at the same time and what not

?A TreeMap stores key-value pairs in sorted key order.

*/

