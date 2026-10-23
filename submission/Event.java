package submission;

/**
 * Represents a single discrete event in the simulation timeline.
 * Sorted chronologically by timestamp.
 */
public class Event implements Comparable<Event> {
    public final double timestamp;
    public final EventType type;
    public final Request request;
    public final Server server;

    public Event(double timestamp, EventType type, Request request, Server server) {
        this.timestamp = timestamp;
        this.type = type;
        this.request = request;
        this.server = server;
    }

    public Event(double timestamp, EventType type, Request request) {
        this(timestamp, type, request, null);
    }

    @Override
    public int compareTo(Event o) {
        int timeCmp = Double.compare(this.timestamp, o.timestamp);
        if (timeCmp != 0) return timeCmp;

        // Secondary ordering: completions execute before new arrivals at the exact same instant to free cores
        if (this.type != o.type) {
            if (this.type == EventType.REQUEST_COMPLETION) return -1;
            if (o.type == EventType.REQUEST_COMPLETION) return 1;
        }

        // Tertiary ordering: tie-break by request ID
        if (this.request != null && o.request != null) {
            return Integer.compare(this.request.rid, o.request.rid);
        }
        return 0;
    }

    @Override
    public String toString() {
        return String.format("Event[t=%.4fs, type=%s, req=%s, srv=%s]",
                timestamp, type, request != null ? "#" + request.rid : "null", server != null ? server.name : "null");
    }
}
