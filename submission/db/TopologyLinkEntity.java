package submission.db;

/**
 * Entity representing a persistent cable link between two topology nodes in SQLite.
 */
public class TopologyLinkEntity {
    private final String sourceId;
    private final String targetId;
    private final double bandwidthGbps;
    private final double latencyMs;
    private final boolean isUp;
    private final int packetsRouted;

    public TopologyLinkEntity(String sourceId, String targetId, double bandwidthGbps, double latencyMs, boolean isUp, int packetsRouted) {
        this.sourceId = sourceId;
        this.targetId = targetId;
        this.bandwidthGbps = bandwidthGbps;
        this.latencyMs = latencyMs;
        this.isUp = isUp;
        this.packetsRouted = packetsRouted;
    }

    public String getSourceId() {
        return sourceId;
    }

    public String getTargetId() {
        return targetId;
    }

    public double getBandwidthGbps() {
        return bandwidthGbps;
    }

    public double getLatencyMs() {
        return latencyMs;
    }

    public boolean isUp() {
        return isUp;
    }

    public int getPacketsRouted() {
        return packetsRouted;
    }
}
