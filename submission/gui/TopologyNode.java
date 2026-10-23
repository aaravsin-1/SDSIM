package submission.gui;

import submission.db.ServerEntity;

import java.util.Objects;

/**
 * Visual node representing an infrastructure element on the GNS3-style topology canvas.
 * Can represent a Client Traffic Generator, Load Balancer Dispatcher, Regional Cloud Gateway,
 * or Server Compute Node.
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
    private String region;
    private int cores;
    private double ramGb;
    private String status; // "ACTIVE", "BUSY", "DRAINING", "OFFLINE"
    private double currentLoadPercent;
    private double currentRps;
    private ServerEntity serverEntity;

    public TopologyNode(String id, String name, NodeType type, double x, double y, String region, int cores, double ramGb) {
        this.id = id;
        this.name = name;
        this.type = type;
        this.x = x;
        this.y = y;
        this.region = region;
        this.cores = cores;
        this.ramGb = ramGb;
        this.status = "ACTIVE";
        this.currentLoadPercent = 0.0;
        this.currentRps = 0.0;
    }

    public static TopologyNode fromServerEntity(ServerEntity s, double x, double y) {
        TopologyNode node = new TopologyNode(s.getId(), s.getName(), NodeType.SERVER, x, y, s.getRegion(), s.getCpuCores(), s.getRamGb());
        node.setStatus(s.getStatus());
        node.setServerEntity(s);
        return node;
    }

    public boolean contains(double px, double py, double radius) {
        double dx = px - x;
        double dy = py - y;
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

    public String getRegion() {
        return region;
    }

    public void setRegion(String region) {
        this.region = region;
    }

    public int getCores() {
        return cores;
    }

    public void setCores(int cores) {
        this.cores = cores;
    }

    public double getRamGb() {
        return ramGb;
    }

    public void setRamGb(double ramGb) {
        this.ramGb = ramGb;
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

    public double getCurrentRps() {
        return currentRps;
    }

    public void setCurrentRps(double currentRps) {
        this.currentRps = currentRps;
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
