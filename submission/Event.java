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

        // Secondary ordering: completions (1) before dispatches (2) before arrivals (3) to free cores and RAM first
        if (this.type != o.type) {
            int p1 = eventTypePriority(this.type);
            int p2 = eventTypePriority(o.type);
            if (p1 != p2) return Integer.compare(p1, p2);
        }

        // Tertiary ordering: tie-break deterministically by request ID
        if (this.request != null && o.request != null) {
            return Integer.compare(this.request.rid, o.request.rid);
        }
        return 0;
    }

    private static int eventTypePriority(EventType type) {
        if (type == null) return 99;
        return switch (type) {
            case REQUEST_COMPLETION -> 1;
            case REQUEST_DISPATCH   -> 2;
            case REQUEST_ARRIVAL    -> 3;
        };
    }

    @Override
    public String toString() {
        return String.format("Event[t=%.4fs, type=%s, req=%s, srv=%s]",
                timestamp, type, request != null ? "#" + request.rid : "null", server != null ? server.name : "null");
    }
}
