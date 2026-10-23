package submission.db;

import submission.Location;
import submission.Server;
import submission.Specs;

import java.util.Objects;

/**
 * Entity representing a server node in the cluster inventory.
 * Maps to the 'servers' table in the relational database.
 */
public class ServerEntity {
    private String id;
    private String name;
    private String region;
    private double latitude;
    private double longitude;
    private int cpuCores;
    private double ramGb;
    private String status;

    public ServerEntity() {
    }

    public ServerEntity(String id, String name, String region, double latitude, double longitude, int cpuCores, double ramGb, String status) {
        this.id = id;
        this.name = name;
        this.region = region;
        this.latitude = latitude;
        this.longitude = longitude;
        this.cpuCores = cpuCores;
        this.ramGb = ramGb;
        this.status = status;
    }

    /**
     * Converts a domain Server object into an entity for persistence.
     */
    public static ServerEntity fromServer(Server server, String status) {
        String region = server.L != null ? server.L.name() : "MUMBAI";
        double lat = server.L != null ? server.L.latitude : 19.0760;
        double lon = server.L != null ? server.L.longitude : 72.8777;
        int cores = (server.S != null && server.S.Cpu != null) ? server.S.Cpu.cores : server.n_cores;
        double ram = (server.S != null && server.S.Ram != null) ? (server.S.Ram.ram / 1024.0) : (server.available_ram / 1024.0);
        return new ServerEntity(Integer.toString(server.sid), server.name, region, lat, lon, cores, ram, status != null ? status : server.status);
    }

    /**
     * Converts this entity into a domain Server object for the simulation engine.
     */
    public Server toServer() {
        Location loc;
        try {
            loc = Location.valueOf(region.toUpperCase().replace("-", "_"));
        } catch (Exception e) {
            loc = Location.MUMBAI;
        }
        Specs specs = Specs.standard(ramGb * 1024.0, 3200.0, cpuCores);
        Server s = new Server(name, loc, specs, 10000);
        s.status = status;
        return s;
    }

    public String getId() {
        return id;
    }

    public void setId(String id) {
        this.id = id;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getRegion() {
        return region;
    }

    public void setRegion(String region) {
        this.region = region;
    }

    public double getLatitude() {
        return latitude;
    }

    public void setLatitude(double latitude) {
        this.latitude = latitude;
    }

    public double getLongitude() {
        return longitude;
    }

    public void setLongitude(double longitude) {
        this.longitude = longitude;
    }

    public int getCpuCores() {
        return cpuCores;
    }

    public void setCpuCores(int cpuCores) {
        this.cpuCores = cpuCores;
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

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        ServerEntity that = (ServerEntity) o;
        return Objects.equals(id, that.id);
    }

    @Override
    public int hashCode() {
        return Objects.hash(id);
    }

    @Override
    public String toString() {
        return "ServerEntity{" +
                "id='" + id + '\'' +
                ", name='" + name + '\'' +
                ", region='" + region + '\'' +
                ", latitude=" + latitude +
                ", longitude=" + longitude +
                ", cpuCores=" + cpuCores +
                ", ramGb=" + ramGb +
                ", status='" + status + '\'' +
                '}';
    }
}
