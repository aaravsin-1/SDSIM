package submission;

import java.io.*;
import java.nio.file.*;
import java.util.*;

/**
 * Zero-dependency JSON parser designed specifically for SDSim configuration files.
 * Supports standard JSON as well as developer-friendly comments (// and /* * /).
 *
 * <p>Malformed input is rejected with an {@link IllegalArgumentException} that names the line and
 * column of the problem. Defaults are used only for keys that are absent; a key that is present
 * but broken (bad syntax, empty array, unknown location, non-numeric value) is an error.
 */
public class JsonConfigParser {

    public static class ConfigResult {
        public final List<Server> servers = new ArrayList<>();
        public final List<Request> requests = new ArrayList<>();
        public String algorithm = "Least Connections";
        public String simulationName = "Default Simulation";
    }

    /**
     * Parses a config file path into a ConfigResult containing servers and requests.
     */
    public static ConfigResult parse(String filePath) throws IOException {
        String content = Files.readString(Path.of(filePath));
        return parseString(content);
    }

    /**
     * @throws IllegalArgumentException if the text is not valid JSON or a present field is invalid
     */
    public static ConfigResult parseString(String jsonContent) {
        ConfigResult result = new ConfigResult();
        String cleaned = stripComments(jsonContent);
        new SyntaxValidator(cleaned).validate();

        // Simple robust token-based extraction
        String simName = extractStringField(cleaned, "simulationName");
        if (simName != null) result.simulationName = simName;

        String algo = extractStringField(cleaned, "algorithm");
        if (algo != null) result.algorithm = algo;

        // Parse servers block
        int serversStart = cleaned.indexOf("\"servers\"");
        if (serversStart != -1) {
            int arrayStart = cleaned.indexOf('[', serversStart);
            int arrayEnd = findMatchingBracket(cleaned, arrayStart);
            if (arrayStart != -1 && arrayEnd != -1) {
                String serversArray = cleaned.substring(arrayStart + 1, arrayEnd);
                List<String> serverObjects = splitJsonObjects(serversArray);
                for (String sObj : serverObjects) {
                    Server s = parseServer(sObj);
                    if (s != null) result.servers.add(s);
                }
            }
            if (result.servers.isEmpty()) {
                throw new IllegalArgumentException("Config error: \"servers\" is present but contains no server objects."
                        + " Remove the key to use the default cluster.");
            }
        }

        // Parse requests block
        int reqStart = cleaned.indexOf("\"requests\"");
        if (reqStart != -1) {
            int arrayStart = cleaned.indexOf('[', reqStart);
            int arrayEnd = findMatchingBracket(cleaned, arrayStart);
            if (arrayStart != -1 && arrayEnd != -1) {
                String reqArray = cleaned.substring(arrayStart + 1, arrayEnd);
                List<String> reqObjects = splitJsonObjects(reqArray);
                for (String rObj : reqObjects) {
                    result.requests.addAll(parseRequests(rObj));
                }
            }
            if (result.requests.isEmpty()) {
                throw new IllegalArgumentException("Config error: \"requests\" is present but produces no requests."
                        + " Remove the key to use the default workload.");
            }
        }

        // If the "servers" key is absent, provide the default cluster
        if (result.servers.isEmpty()) {
            result.servers.addAll(ServerHelper.createStandardCluster());
        }

        // If the "requests" key is absent, provide the default workload
        if (result.requests.isEmpty()) {
            result.requests.addAll(RequestHelper.createMultiRegionBenchmarkWorkload(50));
        }

        return result;
    }

    private static Server parseServer(String obj) {
        String name = extractStringField(obj, "name");
        String locStr = extractStringField(obj, "location");
        Double ramMb = extractDoubleField(obj, "ramMb");
        Double clockSpeed = extractDoubleField(obj, "clockSpeedMhz");
        Double cores = extractDoubleField(obj, "cores");
        Double queueLimit = extractDoubleField(obj, "queueLimit");

        Location loc = parseLocation(locStr);

        double ramVal = ramMb != null ? ramMb : 16384.0;
        double speedVal = clockSpeed != null ? clockSpeed : 3200.0;
        int coreVal = cores != null ? cores.intValue() : 8;
        int qLimit = queueLimit != null ? queueLimit.intValue() : 5000;

        Specs specs = Specs.standard(ramVal, speedVal, coreVal);
        return new Server(name != null ? name : "ConfigServer", loc, specs, qLimit);
    }

    /**
     * Parses one request object. A "count" field expands it into that many requests, spaced by
     * "intervalSec" (default 0, i.e. a simultaneous burst) starting at "arrivalTimeSec".
     */
    private static List<Request> parseRequests(String obj) {
        String query = extractStringField(obj, "query");
        String locStr = extractStringField(obj, "location");
        Double ram = extractDoubleField(obj, "ramMb");
        Double complexity = extractDoubleField(obj, "complexity");
        Double arrival = extractDoubleField(obj, "arrivalTimeSec");
        Double count = extractDoubleField(obj, "count");
        Double interval = extractDoubleField(obj, "intervalSec");

        Location loc = parseLocation(locStr);

        double ramVal = ram != null ? ram : 15.0;
        double compVal = complexity != null ? complexity : 100.0;
        double arrVal = arrival != null ? arrival : 0.0;

        int n = count != null ? Math.max(0, count.intValue()) : 1;
        double gap = interval != null ? Math.max(0.0, interval) : 0.0;
        String baseQuery = query != null ? query : "ConfigReq";

        List<Request> list = new ArrayList<>(n);
        for (int i = 0; i < n; i++) {
            String q = n == 1 ? baseQuery : baseQuery + "-" + (i + 1);
            list.add(new Request(q, new Work(ramVal, compVal), new Time(arrVal + i * gap), loc));
        }
        return list;
    }

    /**
     * Maps an algorithm name from a config file to an implementation (case-insensitive).
     * @throws IllegalArgumentException for unknown names, instead of silently substituting a default.
     */
    public static LoadBalancingAlgorithm resolveAlgorithm(String name) {
        String key = name == null ? "" : name.trim().toLowerCase().replace('_', ' ').replace('-', ' ');
        return switch (key) {
            case "round robin", "rr" -> new RoundRobinAlgorithm();
            case "weighted round robin", "wrr" -> new WeightedRoundRobinAlgorithm();
            case "least connections", "lc" -> new LeastConnectionsAlgorithm();
            case "geo", "geo proximity" -> new GeoProximityAlgorithm();
            case "resource", "resource aware" -> new ResourceAwareAlgorithm();
            case "random" -> new RandomAlgorithm(42);
            case "p2c", "peak ewma", "p2c peak ewma" -> new PeakEwmaP2CAlgorithm();
            case "hpx", "hpx adaptive stealing" -> new HpxAdaptiveStealingAlgorithm();
            case "plgo", "predictive latency gradient" -> new PredictiveLatencyGradientAlgorithm();
            default -> throw new IllegalArgumentException("Unknown load balancing algorithm in config: '" + name
                    + "'. Valid: Round Robin, Weighted Round Robin, Least Connections, Geo-Proximity, Resource-Aware, Random, P2C, HPX, PLGO");
        };
    }

    private static Location parseLocation(String locStr) {
        if (locStr == null) return Location.MUMBAI;
        try {
            return Location.valueOf(locStr.toUpperCase().trim());
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("Config error: unknown location '" + locStr + "'. Valid: "
                    + Arrays.toString(Location.values()));
        }
    }

    /**
     * Replaces comments with spaces (newlines kept) so that line/column numbers in error messages
     * still match the original file.
     */
    private static String stripComments(String str) {
        StringBuilder sb = new StringBuilder(str.length());
        int len = str.length();
        boolean inQuote = false;

        for (int i = 0; i < len; i++) {
            char c = str.charAt(i);
            if (inQuote) {
                sb.append(c);
                if (c == '\\' && i + 1 < len) {
                    sb.append(str.charAt(++i));
                } else if (c == '"') {
                    inQuote = false;
                }
            } else if (c == '"') {
                inQuote = true;
                sb.append(c);
            } else if (c == '/' && i + 1 < len && str.charAt(i + 1) == '/') {
                // Line comment -> blank out up to (not including) the newline
                while (i < len && str.charAt(i) != '\n' && str.charAt(i) != '\r') {
                    sb.append(' ');
                    i++;
                }
                i--;
            } else if (c == '/' && i + 1 < len && str.charAt(i + 1) == '*') {
                int close = str.indexOf("*/", i + 2);
                if (close == -1) {
                    throw SyntaxValidator.error(str, i, "unterminated /* comment");
                }
                for (int k = i; k < close + 2; k++) {
                    char ch = str.charAt(k);
                    sb.append(ch == '\n' || ch == '\r' ? ch : ' ');
                }
                i = close + 1;
            } else {
                sb.append(c);
            }
        }
        return sb.toString();
    }

    private static String extractStringField(String json, String field) {
        String target = "\"" + field + "\"";
        int idx = json.indexOf(target);
        if (idx == -1) return null;
        int colon = json.indexOf(':', idx + target.length());
        if (colon == -1) return null;
        int firstQuote = json.indexOf('"', colon);
        if (firstQuote == -1) return null;
        int secondQuote = json.indexOf('"', firstQuote + 1);
        if (secondQuote == -1) return null;
        return json.substring(firstQuote + 1, secondQuote);
    }

    private static Double extractDoubleField(String json, String field) {
        String target = "\"" + field + "\"";
        int idx = json.indexOf(target);
        if (idx == -1) return null;
        int colon = json.indexOf(':', idx + target.length());
        if (colon == -1) return null;
        int start = colon + 1;
        while (start < json.length() && Character.isWhitespace(json.charAt(start))) {
            start++;
        }
        int end = start;
        while (end < json.length() && isNumberChar(json.charAt(end))) {
            end++;
        }
        if (json.startsWith("null", start)) return null;
        if (start == end) {
            throw new IllegalArgumentException("Config error: field \"" + field + "\" must be a number");
        }
        try {
            return Double.parseDouble(json.substring(start, end));
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("Config error: field \"" + field + "\" has invalid number '"
                    + json.substring(start, end) + "'");
        }
    }

    private static boolean isNumberChar(char c) {
        return Character.isDigit(c) || c == '.' || c == '-' || c == '+' || c == 'e' || c == 'E';
    }

    private static int findMatchingBracket(String s, int openIndex) {
        if (openIndex == -1 || openIndex >= s.length()) return -1;
        char openChar = s.charAt(openIndex);
        char closeChar = (openChar == '[') ? ']' : '}';
        int depth = 0;
        boolean inQuote = false;

        for (int i = openIndex; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '"' && (i == 0 || s.charAt(i - 1) != '\\')) {
                inQuote = !inQuote;
            } else if (!inQuote) {
                if (c == openChar) depth++;
                else if (c == closeChar) {
                    depth--;
                    if (depth == 0) return i;
                }
            }
        }
        return -1;
    }

    private static List<String> splitJsonObjects(String arrayBody) {
        List<String> list = new ArrayList<>();
        int len = arrayBody.length();
        int depth = 0;
        int start = -1;
        boolean inQuote = false;

        for (int i = 0; i < len; i++) {
            char c = arrayBody.charAt(i);
            if (c == '"' && (i == 0 || arrayBody.charAt(i - 1) != '\\')) {
                inQuote = !inQuote;
            } else if (!inQuote) {
                if (c == '{') {
                    if (depth == 0) start = i;
                    depth++;
                } else if (c == '}') {
                    depth--;
                    if (depth == 0 && start != -1) {
                        list.add(arrayBody.substring(start, i + 1));
                        start = -1;
                    }
                }
            }
        }
        return list;
    }

    /**
     * Strict recursive-descent check of JSON syntax (RFC 8259). It only validates; field
     * extraction is done by the methods above once the text is known to be well formed.
     */
    static final class SyntaxValidator {
        private final String s;
        private int pos;

        SyntaxValidator(String s) {
            this.s = s;
        }

        void validate() {
            skipWs();
            if (pos >= s.length()) throw error(s, pos, "file is empty");
            if (s.charAt(pos) != '{') throw error(s, pos, "configuration must be a JSON object starting with '{'");
            value();
            skipWs();
            if (pos < s.length()) throw error(s, pos, "unexpected text after the closing '}'");
        }

        private void value() {
            skipWs();
            if (pos >= s.length()) throw error(s, pos, "unexpected end of file, expected a value");
            char c = s.charAt(pos);
            switch (c) {
                case '{' -> object();
                case '[' -> array();
                case '"' -> string();
                case 't' -> literal("true");
                case 'f' -> literal("false");
                case 'n' -> literal("null");
                default -> {
                    if (c == '-' || Character.isDigit(c)) number();
                    else throw error(s, pos, "unexpected character '" + c + "', expected a value");
                }
            }
        }

        private void object() {
            int open = pos++;
            skipWs();
            if (peek() == '}') { pos++; return; }
            while (true) {
                skipWs();
                if (peek() != '"') throw error(s, pos, pos >= s.length()
                        ? "missing '}' for the object opened at " + where(s, open) : "expected a quoted field name");
                string();
                skipWs();
                if (peek() != ':') throw error(s, pos, "expected ':' after field name");
                pos++;
                value();
                skipWs();
                char c = peek();
                if (c == ',') {
                    pos++;
                    skipWs();
                    if (peek() == '}') throw error(s, pos, "trailing comma before '}'");
                } else if (c == '}') {
                    pos++;
                    return;
                } else {
                    throw error(s, pos, pos >= s.length()
                            ? "missing '}' for the object opened at " + where(s, open) : "expected ',' or '}'");
                }
            }
        }

        private void array() {
            int open = pos++;
            skipWs();
            if (peek() == ']') { pos++; return; }
            while (true) {
                value();
                skipWs();
                char c = peek();
                if (c == ',') {
                    pos++;
                    skipWs();
                    if (peek() == ']') throw error(s, pos, "trailing comma before ']'");
                } else if (c == ']') {
                    pos++;
                    return;
                } else {
                    throw error(s, pos, pos >= s.length()
                            ? "missing ']' for the array opened at " + where(s, open) : "expected ',' or ']'");
                }
            }
        }

        private void string() {
            int open = pos++;
            while (pos < s.length()) {
                char c = s.charAt(pos++);
                if (c == '"') return;
                if (c == '\\') {
                    if (pos >= s.length()) break;
                    char e = s.charAt(pos++);
                    if (e == 'u') {
                        for (int k = 0; k < 4; k++, pos++) {
                            if (pos >= s.length() || Character.digit(s.charAt(pos), 16) < 0) {
                                throw error(s, pos, "invalid \\u escape");
                            }
                        }
                    } else if ("\"\\/bfnrt".indexOf(e) < 0) {
                        throw error(s, pos - 1, "invalid escape '\\" + e + "'");
                    }
                } else if (c == '\n' || c == '\r') {
                    throw error(s, open, "string is not closed on the same line");
                }
            }
            throw error(s, open, "unterminated string");
        }

        private void number() {
            int start = pos;
            if (peek() == '-') pos++;
            if (peek() == '0') {
                pos++;
            } else if (Character.isDigit(peek())) {
                while (Character.isDigit(peek())) pos++;
            } else {
                throw error(s, pos, "invalid number");
            }
            if (peek() == '.') {
                pos++;
                if (!Character.isDigit(peek())) throw error(s, pos, "expected digits after '.'");
                while (Character.isDigit(peek())) pos++;
            }
            if (peek() == 'e' || peek() == 'E') {
                pos++;
                if (peek() == '+' || peek() == '-') pos++;
                if (!Character.isDigit(peek())) throw error(s, pos, "expected digits in exponent");
                while (Character.isDigit(peek())) pos++;
            }
            if (pos == start) throw error(s, pos, "invalid number");
        }

        private void literal(String word) {
            if (!s.startsWith(word, pos)) throw error(s, pos, "unexpected text, expected a value");
            pos += word.length();
        }

        private char peek() {
            return pos < s.length() ? s.charAt(pos) : '\0';
        }

        private void skipWs() {
            while (pos < s.length() && Character.isWhitespace(s.charAt(pos))) pos++;
        }

        static String where(String text, int index) {
            int line = 1, col = 1;
            for (int i = 0; i < Math.min(index, text.length()); i++) {
                if (text.charAt(i) == '\n') { line++; col = 1; } else { col++; }
            }
            return "line " + line + ", column " + col;
        }

        static IllegalArgumentException error(String text, int index, String msg) {
            return new IllegalArgumentException("Malformed JSON at " + where(text, index) + ": " + msg);
        }
    }
}
