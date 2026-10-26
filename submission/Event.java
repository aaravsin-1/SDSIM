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

        // Secondary ordering: completions (1) before timeouts (2) before dispatches (3) before arrivals (4).
        // Completions run first to free cores and RAM, and so a response landing exactly on the deadline succeeds.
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
            case REQUEST_TIMEOUT    -> 2;
            case REQUEST_DISPATCH   -> 3;
            case REQUEST_ARRIVAL    -> 4;
        };
    }

    @Override
    public String toString() {
        return String.format("Event[t=%.4fs, type=%s, req=%s, srv=%s]",
                timestamp, type, request != null ? "#" + request.rid : "null", server != null ? server.name : "null");
    }
}
