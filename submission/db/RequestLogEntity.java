package submission.db;

import java.util.Objects;

/**
 * Entity representing an individual processed request event log.
 * Maps to the 'request_logs' table in the database and is used
 * in transactional batch operations with rollback capabilities.
 */
public class RequestLogEntity {
    private long id;
    private String runId;
    private String requestId;
    private String serverId;
    private double latencyMs;
    private String status;
    private long bytesTransferred;

    public RequestLogEntity() {
    }

    public RequestLogEntity(long id, String runId, String requestId, String serverId, double latencyMs, String status, long bytesTransferred) {
        this.id = id;
        this.runId = runId;
        this.requestId = requestId;
        this.serverId = serverId;
        this.latencyMs = latencyMs;
        this.status = status;
        this.bytesTransferred = bytesTransferred;
    }

    public RequestLogEntity(String runId, String requestId, String serverId, double latencyMs, String status, long bytesTransferred) {
        this(0, runId, requestId, serverId, latencyMs, status, bytesTransferred);
    }

    public long getId() {
        return id;
    }

    public void setId(long id) {
        this.id = id;
    }

    public String getRunId() {
        return runId;
    }

    public void setRunId(String runId) {
        this.runId = runId;
    }

    public String getRequestId() {
        return requestId;
    }

    public void setRequestId(String requestId) {
        this.requestId = requestId;
    }

    public String getServerId() {
        return serverId;
    }

    public void setServerId(String serverId) {
        this.serverId = serverId;
    }

    public double getLatencyMs() {
        return latencyMs;
    }

    public void setLatencyMs(double latencyMs) {
        this.latencyMs = latencyMs;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public long getBytesTransferred() {
        return bytesTransferred;
    }

    public void setBytesTransferred(long bytesTransferred) {
        this.bytesTransferred = bytesTransferred;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        RequestLogEntity that = (RequestLogEntity) o;
        return id == that.id || (Objects.equals(runId, that.runId) && Objects.equals(requestId, that.requestId));
    }

    @Override
    public int hashCode() {
        return Objects.hash(runId, requestId);
    }

    @Override
    public String toString() {
        return "RequestLogEntity{" +
                "id=" + id +
                ", runId='" + runId + '\'' +
                ", requestId='" + requestId + '\'' +
                ", serverId='" + serverId + '\'' +
                ", latencyMs=" + latencyMs +
                ", status='" + status + '\'' +
                '}';
    }
}
