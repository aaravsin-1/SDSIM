/*
Our main goal is to be an accurate simulation / simulation platform
first to build an actual simulator for requests
- functionality to be able to benchmark normal load balancing algorithms 
- and then actually building a load balancer which is not only multi threaded but follows the parallex philisophy taking inspiration from hpx

then we can provide extra functionality to allow people to create better simulations with a graphical interface 
so they can work even more on better load balancing algorithms woth real server traffic , etc.

*/

import java.util.*;
class Location
{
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
            case "MS":
                resolution = 0.001;
            case "US":
                resolution = 0.000001;
            default:
                return 0.000000001;
        }
        return resolution;
    }
}
class Clock
{
    //The discerete event simulator to time events
    //the simulation starts sending requests at a specific time upon whoch the server handles this and adds to the global simulation time
    int start;
    int stop;
    Resolution R;
    //propogation dealy also when we get locations
    Clock(int start,int stop,Resolution R)
    {
        this.start = start;
        this.stop = stop;
        this.R = R;
    }
}
class Simulation
{
    int start;
    int stop;
    double res;
    double time;
    Simulation(Clock c)
    {
        start = c.start;
        stop = c.stop;
        res = c.R.getRes();
        time = start;
    }  
    int run()
    {
        //run everything that needs to run at second 1, run everything that needs to run at second 1+res
        for(int i = start;i<=stop;i++)
        {
            //allow server to get a request
            //basically run a command so that a request is sent to the server and it processes it
            //we need to make a decision will this be controlled by main if so then the simulation class needs all details of servers and requests
            //or we make it simple and static where we run the code here only of main and in main we just run simulation
            //personally best design is we keep it dynamic it gets details from the main code and just runs based on number of servers, load balancing algo, and thus requests

            time +=res;
            
        }

        this.end();
        return 0;
    }
    void end()
    {
        System.out.println("elapsed time:"+time);
        //end simultion
    }
}
class Work
{
    //every request to be as accurate as possible for simulation 
    //for now a request is assigned a random amount of work
    //and the server based on the random amount of work takes that much time(discrete time) to solve that query and this time we haver to track
    //for simulation purposes
}

class Request
{
    //define atributes of a request
    //later on should take any type T so qury can be anything and also make it more relaistic so we can have a whole class as a type like http request...
    
    int rid;
    int done;
    String query;
    Location l;
    static int n_request= 0;
    Request(String q)
    {
        n_request++;
        rid = n_request;
        done = 0;
        this.query = q;
    }
    void process()
    {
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
class Server
{
    //define attributes of a server
    int sid;
    static int n_server =0;
    ArrayList<Request> requests;
    void add(Request r)
    {
        requests.add(r);
    }
    void process(int rid)
    {
        for(Request r: requests)
        {
            if(r.rid == rid)
            {
                r.process();
            }
        }
    } 
    int backlog()
    {
        return requests.size();
    }
    Server()
    {
        n_server++;
        sid = n_server;
        requests = new ArrayList<>();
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
        //allow reading requests from a specified text file


        Queue<Request> MessageQueue = new ArrayDeque<>();
        String message="";
        System.out.println("Input your message requests and input <stop> to stop:");
        ArrayList<Request> temp_check = new ArrayList<>();
        while(!message.equals("stop"))
        {
            message = s1.nextLine();
            if(message.equals("stop"))
            {
                break;
            }
            Request r = new Request(message);
            temp_check.add(r);
            MessageQueue.add(r);
            //add a bunch of requests to the message queue
        }

        //we need a discrete simulation of the server processing these requests
        //we will create a offiial disceret event simulator clock but for now lets do a for loop
        Server S1 = new Server();
        while(!MessageQueue.isEmpty())
        {
            S1.add(MessageQueue.poll());
        }
        
        int n_req = S1.backlog();
        int done = 0;
        System.out.println("##############PROCESSING###############");
        for(int i = 1;i<=n_req;i++)
        {
            S1.process(i);
            done++;
            System.out.println("processed:"+done+"/"+n_req);
        }
        System.out.println("Confirming each request was processed:");
        System.out.printf("%-6s %-24s %-6s %n",
                "ID","Query","Status"
            );
        for(Request r:temp_check)
        {
            String status = "";
            if(r.done==1)
            {
                status += "done";
            }
            else{
                status += "failed";
            }
            // System.out.println("Request ID      Request Message     Request Status");
            // {
            //     //i need a io manipulator to make sure that the table is printed perfectly
            //     System.out.println(r.rid+"      "+r.query +"      "+r.done);
            // }

            
            System.out.printf("%-6s %-24s %-6s %n",
                r.rid,formatQuery(r.query,24),status
            );
        }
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

*/