import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.io.IOException;
import java.io.OutputStream;
import java.math.BigDecimal;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executors;
import java.util.function.Function;

public class VaruosadeApi {

    static final int PAGE_SIZE = 30;
    static final int COLUMN_COUNT = 11;
    static final String SEARCH_PREFIX = "/spare-parts/search/";
    static final Charset CP1257 = Charset.forName("windows-1257");
    static final Charset CP850 = Charset.forName("IBM850");

    
    static final List<String> TEXT_FIELDS = Arrays.asList("sn", "name", "brand");
    static final List<String> NUM_FIELDS = Arrays.asList(
            "stock_1", "stock_2", "stock_3", "stock_4", "stock_5", "netprice", "price");

    
    static class Part {
        String sn;
        String name;
        String brand;
        String snLower;   
        String nameLower;
        double[] nums;
    }

    static List<Part> parts = new ArrayList<>();

    public static void main(String[] args) throws Exception {
        String fileName = args.length > 0 ? args[0] : "LE.txt";
        if (args.length == 0 && !new File(fileName).exists()) {
            fileName = "Varuosade-API--HAJUSRAKENDUSED-main/LE.txt";
        }
        if (!new File(fileName).exists()) {
            System.out.println("Faili ei leitud: " + fileName);
            System.exit(1);
        }

        loadPartsFromFile(fileName);
        System.out.println("Varuosad on mällu laaditud: " + parts.size());

        HttpServer server = HttpServer.create(
                new InetSocketAddress(InetAddress.getLoopbackAddress(), 3300), 0);
        server.createContext("/spare-parts", VaruosadeApi::handleSpareParts);
        server.setExecutor(Executors.newFixedThreadPool(8));
        server.start();
        System.out.println("Server töötab: http://localhost:3300/spare-parts");
    }

    
    static void loadPartsFromFile(String fileName) {
        int skipped = 0;
        
        try (BufferedReader br = new BufferedReader(
                new FileReader(fileName, StandardCharsets.ISO_8859_1))) {
            String line;
            int lineNo = 0;

            while ((line = br.readLine()) != null) {
                lineNo++;
                if (line.trim().isEmpty()) {
                    continue;
                }

                String[] cols = line.split("\t", -1);
                if (cols.length != COLUMN_COUNT) {
                    skipped++;
                    if (skipped <= 5) {
                        System.out.println("Rida " + lineNo + " jäi vahele: oodati "
                                + COLUMN_COUNT + " veergu, leiti " + cols.length);
                    }
                    continue;
                }
                for (int i = 0; i < cols.length; i++) {
                    cols[i] = decodeField(clean(cols[i]));
                }

                Part p = new Part();
                p.sn = cols[0];
                p.name = cols[1];
                p.brand = cols[9].intern(); 
                p.snLower = p.sn.toLowerCase();
                p.nameLower = p.name.toLowerCase();
                p.nums = new double[] {
                    parseNumber(cols[2]), parseNumber(cols[3]), parseNumber(cols[4]),
                    parseNumber(cols[5]), parseNumber(cols[6]),
                    parseNumber(cols[8]), parseNumber(cols[10])
                };
                parts.add(p);
            }
        } catch (IOException e) {
            System.out.println("Viga faili lugemisel: " + e.getMessage());
        }
        if (skipped > 0) {
            System.out.println("Vahele jäetud ridu kokku: " + skipped);
        }
    }

    
    static String clean(String s) {
        s = s.trim();
        if (s.startsWith("\"") && s.endsWith("\"") && s.length() >= 2) {
            s = s.substring(1, s.length() - 1);
        }
        return s.trim();
    }

    
    static double parseNumber(String s) {
        try {
            double d = Double.parseDouble(s.replace(',', '.'));
            return Double.isFinite(d) ? d : Double.NaN;
        } catch (NumberFormatException e) {
            return Double.NaN;
        }
    }

    
    static String decodeField(String value) {
        boolean ascii = true;
        for (int i = 0; i < value.length(); i++) {
            if (value.charAt(i) > 127) {
                ascii = false;
            }
        }
        if (ascii) {
            return value;
        }

        byte[] raw = value.getBytes(StandardCharsets.ISO_8859_1);
        StringBuilder sb = new StringBuilder();
        int i = 0;
        while (i < raw.length) {
            int len = utf8CharLength(raw, i);
            if (len > 1) {
                sb.append(new String(raw, i, len, StandardCharsets.UTF_8));
                i += len;
            } else {
                String s = new String(raw, i, 1, CP1257);
                if (s.equals("\uFFFD")) { 
                    s = new String(raw, i, 1, CP850);
                }
                sb.append(s);
                i++;
            }
        }
        return sb.toString();
    }

    
    static int utf8CharLength(byte[] raw, int i) {
        int b = raw[i] & 0xFF;
        int len = 1;
        if (b >= 0xC2 && b <= 0xDF) {
            len = 2;
        } else if (b >= 0xE0 && b <= 0xEF) {
            len = 3;
        } else if (b >= 0xF0 && b <= 0xF4) {
            len = 4;
        }
        if (i + len > raw.length) {
            return 1;
        }
        for (int k = 1; k < len; k++) {
            int next = raw[i + k] & 0xFF;
            if (next < 0x80 || next > 0xBF) { 
                return 1;
            }
        }
        return len;
    }

   
    static void handleSpareParts(HttpExchange exchange) throws IOException {
        try {
            if (!"GET".equalsIgnoreCase(exchange.getRequestMethod())) {
                sendJson(exchange, 405, errorJson("Only GET allowed"));
                return;
            }

            
            String path = exchange.getRequestURI().getRawPath();
            String searchTerm = "";
            if (path.startsWith(SEARCH_PREFIX)) {
                
                searchTerm = URLDecoder.decode(
                        path.substring(SEARCH_PREFIX.length()).replace("+", "%2B"),
                        StandardCharsets.UTF_8).toLowerCase();
            } else if (!path.equals("/spare-parts") && !path.equals("/spare-parts/")) {
                sendJson(exchange, 404, errorJson("Endpoint not found"));
                return;
            }

            
            Map<String, String> params = parseQuery(exchange.getRequestURI().getRawQuery());
            int page = params.containsKey("page") ? parsePositiveInt(params.get("page")) : 1;
            String nameFilter = getParam(params, "name").toLowerCase();
            String snFilter = getParam(params, "sn").toLowerCase();
            String sortParam = getParam(params, "sort");

            Comparator<Part> comparator = null;
            if (!sortParam.isEmpty()) {
                boolean desc = sortParam.startsWith("-");
                String field = (desc ? sortParam.substring(1) : sortParam).toLowerCase();
                comparator = buildComparator(field, desc);
            }

            
            List<Part> filtered = new ArrayList<>();
            for (Part p : parts) {
                boolean matchesName = nameFilter.isEmpty() || p.nameLower.contains(nameFilter);
                boolean matchesSn = snFilter.isEmpty() || p.snLower.contains(snFilter);
                boolean matchesSearch = searchTerm.isEmpty()
                        || p.nameLower.contains(searchTerm) || p.snLower.contains(searchTerm);
                if (matchesName && matchesSn && matchesSearch) {
                    filtered.add(p);
                }
            }

            
            if (comparator != null) {
                filtered.sort(comparator);
            }

           
            int total = filtered.size();
            int from = (int) Math.min((long) (page - 1) * PAGE_SIZE, total);
            int to = Math.min(from + PAGE_SIZE, total);

            sendJson(exchange, 200, toJson(page, total, filtered.subList(from, to)));

        } catch (IllegalArgumentException e) {
            sendJson(exchange, 400, errorJson(e.getMessage())); // kasutaja viga
        } catch (Exception e) {
            System.out.println("Viga päringu töötlemisel: " + e);
            sendJson(exchange, 500, errorJson("Internal error")); // meie viga
        }
    }

    static Comparator<Part> buildComparator(String field, boolean desc) {
        int idx = NUM_FIELDS.indexOf(field);
        if (idx < 0 && !TEXT_FIELDS.contains(field)) {
            throw new IllegalArgumentException("sort must be one of: "
                    + String.join(", ", TEXT_FIELDS) + ", " + String.join(", ", NUM_FIELDS));
        }

        if (idx >= 0) {
            
            return (a, b) -> {
                double x = a.nums[idx];
                double y = b.nums[idx];
                boolean nx = Double.isNaN(x);
                boolean ny = Double.isNaN(y);
                if (nx || ny) {
                    return nx == ny ? 0 : (nx ? 1 : -1);
                }
                int cmp = Double.compare(x, y);
                return desc ? -cmp : cmp;
            };
        }

        Function<Part, String> getter;
        if (field.equals("sn")) {
            getter = p -> p.sn;
        } else if (field.equals("name")) {
            getter = p -> p.name;
        } else {
            getter = p -> p.brand;
        }
        Comparator<Part> byText = Comparator.comparing(getter, String.CASE_INSENSITIVE_ORDER);
        return desc ? byText.reversed() : byText;
    }

    static int parsePositiveInt(String value) {
        try {
            int n = Integer.parseInt(value);
            if (n >= 1) {
                return n;
            }
        } catch (NumberFormatException e) {
            // langeb alla ja annab vea
        }
        throw new IllegalArgumentException("page must be a positive integer");
    }

    static String getParam(Map<String, String> params, String key) {
        String v = params.get(key);
        return v == null ? "" : v;
    }

    
    static Map<String, String> parseQuery(String rawQuery) {
        Map<String, String> map = new HashMap<>();
        if (rawQuery == null || rawQuery.isEmpty()) {
            return map;
        }
        for (String pair : rawQuery.split("&")) {
            if (pair.isEmpty()) {
                continue;
            }
            String[] kv = pair.split("=", 2);
            String key = URLDecoder.decode(kv[0], StandardCharsets.UTF_8);
            String val = kv.length > 1 ? URLDecoder.decode(kv[1], StandardCharsets.UTF_8) : "";
            if (map.containsKey(key)) {
                throw new IllegalArgumentException(key + " may only be specified once");
            }
            map.put(key, val);
        }
        return map;
    }

    
    static String toJson(int page, int total, List<Part> items) {
        int totalPages = (int) Math.ceil(total / (double) PAGE_SIZE);

        StringBuilder sb = new StringBuilder();
        sb.append("{\"page\":").append(page);
        sb.append(",\"page_size\":").append(PAGE_SIZE);
        sb.append(",\"total\":").append(total);
        sb.append(",\"total_pages\":").append(totalPages);
        sb.append(",\"items\":[");

        for (int i = 0; i < items.size(); i++) {
            Part p = items.get(i);
            if (i > 0) {
                sb.append(",");
            }
            sb.append("{\"sn\":\"").append(escapeJson(p.sn)).append("\"");
            sb.append(",\"name\":\"").append(escapeJson(p.name)).append("\"");
            for (int n = 0; n < 5; n++) { // stock_1 ... stock_5
                appendNumber(sb, NUM_FIELDS.get(n), p.nums[n]);
            }
            appendNumber(sb, "netprice", p.nums[5]);
            sb.append(",\"brand\":\"").append(escapeJson(p.brand)).append("\"");
            appendNumber(sb, "price", p.nums[6]);
            sb.append("}");
        }

        sb.append("]}");
        return sb.toString();
    }

   
    static void appendNumber(StringBuilder sb, String key, double d) {
        sb.append(",\"").append(key).append("\":");
        if (Double.isNaN(d)) {
            sb.append("null");
        } else if (d == Math.rint(d) && Math.abs(d) < 1e15) {
            sb.append((long) d);
        } else {
            sb.append(BigDecimal.valueOf(d).toPlainString());
        }
    }

    static String errorJson(String message) {
        return "{\"error\":\"" + escapeJson(message) + "\"}";
    }

    static String escapeJson(String s) {
        StringBuilder sb = new StringBuilder();
        for (char c : s.toCharArray()) {
            switch (c) {
                case '\\': sb.append("\\\\"); break;
                case '"': sb.append("\\\""); break;
                case '\n': sb.append("\\n"); break;
                case '\r': sb.append("\\r"); break;
                case '\t': sb.append("\\t"); break;
                default:
                    if (c < 0x20) {
                        sb.append(String.format("\\u%04x", (int) c));
                    } else {
                        sb.append(c);
                    }
            }
        }
        return sb.toString();
    }

    static void sendJson(HttpExchange exchange, int statusCode, String json) throws IOException {
        byte[] bytes = json.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json; charset=utf-8");
        exchange.sendResponseHeaders(statusCode, bytes.length);
        try (OutputStream os = exchange.getResponseBody()) {
            os.write(bytes);
        }
    }
}
