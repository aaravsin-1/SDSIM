package submission.gui;

import submission.Location;
import submission.Server;
import submission.Specs;
import submission.db.ServerEntity;

import java.util.Objects;

/**
 * Visual node representing an infrastructure element on the GNS3-style topology canvas.
 * Can represent a Client Traffic Generator, Load Balancer Dispatcher, Regional Cloud Gateway,
 * or Server Compute Node. Directly converts into real simulator Server objects.
 */
public class TopologyNode {

    public enum NodeType {
        CLIENT,
        LOAD_BALANCER,
        SERVER,
        CLOUD_REGION
    }

    private final String id;
    private String name;
    private final NodeType type;
    private double x;
    private double y;
    private Location location;
    private int cores;
    private double clockSpeedMhz;
    private double ramGb;
    private int queueLimit;
    private String status; // "ACTIVE", "DRAINING", "OFFLINE"
    private double currentLoadPercent;
    private int totalCompleted;
    private int totalDropped;
    private String ipAddress;
    private int port;
    private int currentQueueDepth;
    private double clientRateRps = 250.0;
    private double requestRamMb = 128.0;
    private double requestComplexity = 100.0;
    private String workloadType = "Standard Web Application";
    private ServerEntity serverEntity;
    private static int clientIpCounter = 21;
    private static int serverIpCounter = 11;
    private static int lbIpCounter = 1;

    public static synchronized void resetIpCounters() {
        clientIpCounter = 21;
        serverIpCounter = 11;
        lbIpCounter = 1;
    }

    private static String generateDefaultIp(NodeType type, Location loc) {
        if (type == NodeType.CLIENT) {
            return "198.51.100." + (clientIpCounter++);
        } else if (type == NodeType.LOAD_BALANCER) {
            return "10.0.0." + (lbIpCounter++);
        } else if (type == NodeType.CLOUD_REGION) {
            return "172.16." + (loc != null ? (loc.ordinal() + 1) : 1) + ".1";
        } else {
            int subnet = loc != null ? (loc.ordinal() + 1) : 1;
            return "10." + subnet + ".1." + (serverIpCounter++);
        }
    }

    private static int generateDefaultPort(NodeType type) {
        if (type == NodeType.CLIENT) return 44321;
        if (type == NodeType.LOAD_BALANCER) return 80;
        if (type == NodeType.CLOUD_REGION) return 500;
        return 8080;
    }

    public TopologyNode(String id, String name, NodeType type, double x, double y, Location location, int cores, double clockSpeedMhz, double ramGb, int queueLimit) {
        this(id, name, type, x, y, location, cores, clockSpeedMhz, ramGb, queueLimit, generateDefaultIp(type, location), generateDefaultPort(type));
    }

    public TopologyNode(String id, String name, NodeType type, double x, double y, Location location, int cores, double clockSpeedMhz, double ramGb, int queueLimit, String ipAddress, int port) {
        this.id = id;
        this.name = name;
        this.type = type;
        this.x = x;
        this.y = y;
        this.location = location != null ? location : Location.MUMBAI;
        this.cores = cores;
        this.clockSpeedMhz = clockSpeedMhz > 0 ? clockSpeedMhz : 3200.0;
        this.ramGb = ramGb > 0 ? ramGb : 16.0;
        this.queueLimit = queueLimit > 0 ? queueLimit : 1000;
        this.status = "ACTIVE";
        this.currentLoadPercent = 0.0;
        this.totalCompleted = 0;
        this.totalDropped = 0;
        this.currentQueueDepth = 0;
        this.ipAddress = (ipAddress != null && !ipAddress.isEmpty()) ? ipAddress : generateDefaultIp(type, this.location);
        this.port = port > 0 ? port : generateDefaultPort(type);
    }

    public TopologyNode(String id, String name, NodeType type, double x, double y, String region, int cores, double ramGb) {
        this(id, name, type, x, y, parseLocation(region), cores, 3200.0, ramGb, 1000);
    }

    private static Location parseLocation(String reg) {
        if (reg == null) return Location.MUMBAI;
        try {
            return Location.valueOf(reg.trim().toUpperCase().replace("-", "_"));
        } catch (Exception e) {
            return Location.MUMBAI;
        }
    }

    public static TopologyNode fromServerEntity(ServerEntity s, double x, double y) {
        Location loc = parseLocation(s.getRegion());
        TopologyNode node = new TopologyNode(s.getId(), s.getName(), NodeType.SERVER, x, y, loc, s.getCpuCores(), 3200.0, s.getRamGb(), 1000);
        node.setStatus(s.getStatus());
        node.setServerEntity(s);
        return node;
    }

    /**
     * Converts this visual node into an actual domain Server for the simulation engine.
     */
    public Server toServer() {
        if (type != NodeType.SERVER) {
            throw new IllegalStateException("Node '" + name + "' is a " + type + ", not a SERVER. Cannot convert to backend server.");
        }
        Specs specs = Specs.standard(ramGb * 1024.0, clockSpeedMhz, cores);
        Server s = new Server(name, location, specs, queueLimit);
        s.status = status;
        return s;
    }

    public boolean contains(double px, double py, double radius) {
        double dx = Math.abs(px - x);
        double dy = Math.abs(py - y);
        if (dx <= 48 && dy <= 30) return true;
        return (dx * dx + dy * dy) <= (radius * radius);
    }

    public String getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public NodeType getType() {
        return type;
    }

    public double getX() {
        return x;
    }

    public void setX(double x) {
        this.x = x;
    }

    public double getY() {
        return y;
    }

    public void setY(double y) {
        this.y = y;
    }

    public Location getLocation() {
        return location;
    }

    public void setLocation(Location location) {
        this.location = location != null ? location : Location.MUMBAI;
    }

    public String getRegion() {
        return location.name();
    }

    public void setRegion(String region) {
        this.location = parseLocation(region);
    }

    public int getCores() {
        return cores;
    }

    public void setCores(int cores) {
        this.cores = cores;
    }

    public double getClockSpeedMhz() {
        return clockSpeedMhz;
    }

    public void setClockSpeedMhz(double clockSpeedMhz) {
        this.clockSpeedMhz = clockSpeedMhz;
    }

    public double getRamGb() {
        return ramGb;
    }

    public void setRamGb(double ramGb) {
        this.ramGb = ramGb;
    }

    public int getQueueLimit() {
        return queueLimit;
    }

    public void setQueueLimit(int queueLimit) {
        this.queueLimit = queueLimit;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public double getCurrentLoadPercent() {
        return currentLoadPercent;
    }

    public void setCurrentLoadPercent(double currentLoadPercent) {
        this.currentLoadPercent = Math.max(0.0, Math.min(100.0, currentLoadPercent));
    }

    public int getTotalCompleted() {
        return totalCompleted;
    }

    public void setTotalCompleted(int totalCompleted) {
        this.totalCompleted = totalCompleted;
    }

    public int getTotalDropped() {
        return totalDropped;
    }

    public void setTotalDropped(int totalDropped) {
        this.totalDropped = totalDropped;
    }

    public String getIpAddress() {
        return ipAddress;
    }

    public void setIpAddress(String ipAddress) {
        this.ipAddress = ipAddress;
    }

    public int getPort() {
        return port;
    }

    public void setPort(int port) {
        this.port = port;
    }

    public int getCurrentQueueDepth() {
        return currentQueueDepth;
    }

    public void setCurrentQueueDepth(int currentQueueDepth) {
        this.currentQueueDepth = Math.max(0, currentQueueDepth);
    }

    public double getClientRateRps() {
        return clientRateRps;
    }

    public void setClientRateRps(double clientRateRps) {
        this.clientRateRps = Math.max(1.0, clientRateRps);
    }

    public double getRequestRamMb() {
        return requestRamMb;
    }

    public void setRequestRamMb(double requestRamMb) {
        this.requestRamMb = Math.max(1.0, requestRamMb);
    }

    public double getRequestComplexity() {
        return requestComplexity;
    }

    public void setRequestComplexity(double requestComplexity) {
        this.requestComplexity = Math.max(1.0, requestComplexity);
    }

    public String getWorkloadType() {
        return workloadType;
    }

    public void setWorkloadType(String workloadType) {
        this.workloadType = (workloadType != null && !workloadType.isEmpty()) ? workloadType : "Standard Web Application";
    }

    public void determineWorkloadType() {
        if (requestRamMb >= 4096.0 || requestComplexity >= 2000.0) {
            this.workloadType = "Heavy AI / LLM Inference";
        } else if (requestRamMb >= 1024.0 || requestComplexity >= 400.0) {
            this.workloadType = "Heavy Compute Batch";
        } else if (requestRamMb <= 48.0 && requestComplexity <= 50.0) {
            this.workloadType = "Lightweight Microservice";
        } else if (Math.abs(requestRamMb - 128.0) < 1.0 && Math.abs(requestComplexity - 100.0) < 1.0) {
            this.workloadType = "Standard Web Application";
        } else {
            this.workloadType = "Custom Workload";
        }
    }

    public String getWorkloadBadge() {
        if (requestRamMb >= 1024.0) {
            return String.format("WL: %.0fG / %.0fc", requestRamMb / 1024.0, requestComplexity);
        } else {
            return String.format("WL: %.0fM / %.0fc", requestRamMb, requestComplexity);
        }
    }

    public TopologyNode cloneWithOffset(double dx, double dy, String newId, String newName) {
        TopologyNode clone = new TopologyNode(newId, newName, type, x + dx, y + dy, location, cores, clockSpeedMhz, ramGb, queueLimit);
        clone.setStatus(status);
        clone.setIpAddress(ipAddress);
        clone.setPort(port);
        clone.setClientRateRps(clientRateRps);
        clone.setRequestRamMb(requestRamMb);
        clone.setRequestComplexity(requestComplexity);
        clone.setWorkloadType(workloadType);
        return clone;
    }

    public ServerEntity getServerEntity() {
        return serverEntity;
    }

    public void setServerEntity(ServerEntity serverEntity) {
        this.serverEntity = serverEntity;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        TopologyNode that = (TopologyNode) o;
        return Objects.equals(id, that.id);
    }

    @Override
    public int hashCode() {
        return Objects.hash(id);
    }
}
