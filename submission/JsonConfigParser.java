package submission;

import java.io.*;
import java.nio.file.*;
import java.util.*;

/**
 * Zero-dependency JSON parser designed specifically for JPLB configuration files.
 * Supports standard JSON as well as developer-friendly comments (// and /* * /).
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

    public static ConfigResult parseString(String jsonContent) {
        ConfigResult result = new ConfigResult();
        String cleaned = stripComments(jsonContent);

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
                    Request r = parseRequest(rObj);
                    if (r != null) result.requests.add(r);
                }
            }
        }

        // If no servers defined in config, provide default cluster
        if (result.servers.isEmpty()) {
            result.servers.addAll(ServerHelper.createStandardCluster());
        }

        // If no requests defined, provide default workload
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

        Location loc = Location.MUMBAI;
        if (locStr != null) {
            try {
                loc = Location.valueOf(locStr.toUpperCase().trim());
            } catch (Exception ignored) {}
        }

        double ramVal = ramMb != null ? ramMb : 16384.0;
        double speedVal = clockSpeed != null ? clockSpeed : 3200.0;
        int coreVal = cores != null ? cores.intValue() : 8;
        int qLimit = queueLimit != null ? queueLimit.intValue() : 5000;

        Specs specs = Specs.standard(ramVal, speedVal, coreVal);
        return new Server(name != null ? name : "ConfigServer", loc, specs, qLimit);
    }

    private static Request parseRequest(String obj) {
        String query = extractStringField(obj, "query");
        String locStr = extractStringField(obj, "location");
        Double ram = extractDoubleField(obj, "ramMb");
        Double complexity = extractDoubleField(obj, "complexity");
        Double arrival = extractDoubleField(obj, "arrivalTimeSec");
        Double count = extractDoubleField(obj, "count");

        Location loc = Location.MUMBAI;
        if (locStr != null) {
            try {
                loc = Location.valueOf(locStr.toUpperCase().trim());
            } catch (Exception ignored) {}
        }

        double ramVal = ram != null ? ram : 15.0;
        double compVal = complexity != null ? complexity : 100.0;
        double arrVal = arrival != null ? arrival : 0.0;

        Work work = new Work(ramVal, compVal);
        return new Request(query != null ? query : "ConfigReq", work, new Time(arrVal), loc);
    }

    private static String stripComments(String str) {
        StringBuilder sb = new StringBuilder();
        int len = str.length();
        boolean inQuote = false;

        for (int i = 0; i < len; i++) {
            char c = str.charAt(i);
            if (c == '"' && (i == 0 || str.charAt(i - 1) != '\\')) {
                inQuote = !inQuote;
                sb.append(c);
            } else if (!inQuote && c == '/' && i + 1 < len && str.charAt(i + 1) == '/') {
                // Line comment -> skip till newline
                while (i < len && str.charAt(i) != '\n' && str.charAt(i) != '\r') {
                    i++;
                }
            } else if (!inQuote && c == '/' && i + 1 < len && str.charAt(i + 1) == '*') {
                // Block comment -> skip till */
                i += 2;
                while (i + 1 < len && !(str.charAt(i) == '*' && str.charAt(i + 1) == '/')) {
                    i++;
                }
                i++; // skip /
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
        while (end < json.length() && (Character.isDigit(json.charAt(end)) || json.charAt(end) == '.' || json.charAt(end) == '-')) {
            end++;
        }
        if (start == end) return null;
        try {
            return Double.parseDouble(json.substring(start, end));
        } catch (Exception e) {
            return null;
        }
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
}
