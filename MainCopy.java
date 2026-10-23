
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
    double time;

    Time(double time)
    {
        this.time = time;
    } 
        
}
class Simulation
{
    int start;
    int stop;
    double res;
    Time current_time;
    void update_time(Time processing_time)
    {
        current_time.time+=processing_time.time;
    }
    ArrayList<Server> ServerList;
    ArrayList<Request> RequestList = new ArrayList<>();
    TreeMap<Double, List<Request>> scheduledRequests = new TreeMap<>();
           Request request;
    Simulation(int stop,ArrayList<Server> ServerList,ArrayList<Request> RequestList)
    {
        this.start = 0;
        this.stop = stop;
        current_time.time = start;
        this.RequestList = RequestList;
        this.ServerList = ServerList;
    }  
    void init()
    {
        for(Request r:RequestList)
        {
            double time = r.simTime.time;
            scheduledRequests
                .computeIfAbsent(time, t -> new ArrayList<>())
                .add(request);
        }
    }
    void runBatch(Server S)
    {
        Map.Entry<Double, List<Request>> next = scheduledRequests.pollFirstEntry();

            if(next!=null)
            {
                double event_time = next.getKey();
                List<Request> batch = next.getValue();


                 
                double process_time = S.schedule(batch);
                current_time.time+=process_time;
            }
        
    }
    int run()
    {

        Server S1 = ServerList.get(0);
        
        for(int i = start;i<=stop;i++)
        {
            
                 
            
           
           runBatch(S1);
        

            

        }

        this.end();
        return 0;
    }
    void end()
    {
        System.out.println("elapsed time:"+current_time.time);
    }
}

class Work
{
    double ram;
    double complexity;
    int status=0;
    Work(double r, double c)
    {
        this.ram = r;
        this.complexity = c;
    }
    void fail()
    {
        status = -1;
    }

}
class Network{
}
class RequestHelper
{
}
class Request
{
    int rid;
    int done;
    String query;
    Location l;
    static int n_request= 0;
    Time processing_time;
    Time simTime;
    Work unit;
    Request(String q,Work w,Time simTime)
    {
        n_request++;
        rid = n_request;
        done = 0;
        this.query = q;
        this.unit = w;
        this.simTime = simTime;
    }
    void process(Simulation S)
    {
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

}
class RAM
{
    double ram;//in MB 
    double speed;
    RAM(double ram)
    {
        this.ram = ram;
    }
}
class CPU
{
    double clockspeed;//in hertz
    int cores;
    CPU(double cs,int c)
    {
        this.clockspeed = cs;
        this.cores = c;
    }
}
class Specs
{
    RAM Ram;
    CPU Cpu;
    Specs(RAM R, CPU C)
    {
        this.Ram = R;
        this.Cpu = C;
    }

}
class ServerHelper
{
}
class Server
{
    Location L;
    Specs S;
    int sid;
    static int n_server =0;
    ArrayList<Request> requests;
    double avalaible_ram = S.Ram.ram;
    double clock_speed = S.Cpu.clockspeed;
    int n_cores = S.Cpu.cores;
    String status="";
    Server()
    {
        n_server++;
        sid = n_server;
        requests = new ArrayList<>();
        if (n_cores <= 0) 
        {
            throw new IllegalStateException("Number of cores must be positive");
        }
    }
    void add(Request r)
    {
        requests.add(r);
    }
    void process(int rid,Simulation Sim)
    {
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
        int n_request = Batch.size(); 
        double processing_time = 0;
        if(n_request>n_cores)
        {

            double durations[] = new double[n_request];
            for(int i = 0;i<n_request;i++)
            {
                durations[i] = doWork(Batch.get(i).unit);
            }

            int k = n_cores;
            ArrayList<Double> cores_working = new ArrayList<>();
            for(int i = 0;i<n_cores;i++)
                {
                    cores_working.add(durations[i]);
                }
            while(k<n_request)
            {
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
                for (int i = 0; i < cores_working.size(); i++) 
                {
                    cores_working.set(i, cores_working.get(i) - min);
                }
                cores_working.set(pos, durations[k]);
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
            double max = 0;
            for(Request R:Batch)
            {
                double duration = doWork(R.unit);
                if(duration>max)
                {
                    max = duration;
                }
            }

            processing_time = max;
        }

        return processing_time;
    }
    double doWork(Work w)
    {
        double duration = 0;
        if(status.equals("ram overload"))
        {
            w.fail();

        }
        avalaible_ram -= w.ram;
        if(avalaible_ram<=0)
        {
            System.out.println("Server overloaded");
            status = "Ram overload";
        }
        else{
            status = "OK";
        }
        
        duration = w.complexity/clock_speed;
 
        avalaible_ram+=w.ram;
        w.status = 1;
        return duration;

    }
    void send(Request R)
    {
        n_cores--;
        if(n_cores == 0)
        {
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
}

public class MainCopy
{
    static String formatQuery(String s,int n)
    {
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
            
            


        }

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

            
            System.out.printf("%-6s %-24s %-6s %n",
                r.rid,formatQuery(r.query,24),status
            );
        }
    }
}



