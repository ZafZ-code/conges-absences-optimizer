package server;

import com.sun.net.httpserver.HttpExchange;
import util.JsonUtils;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

public class SseNotificationHub {
    private final Map<Integer, List<HttpExchange>> clients = new ConcurrentHashMap<>();

    public void subscribe(int userId, HttpExchange exchange) throws IOException {
        exchange.getResponseHeaders().set("Content-Type", "text/event-stream; charset=UTF-8");
        exchange.getResponseHeaders().set("Cache-Control", "no-cache");
        exchange.getResponseHeaders().set("Connection", "keep-alive");
        exchange.getResponseHeaders().set("Access-Control-Allow-Origin", "*");
        exchange.sendResponseHeaders(200, 0);

        OutputStream os = exchange.getResponseBody();
        os.write("event: connected\ndata: {\"status\":\"ok\"}\n\n".getBytes(StandardCharsets.UTF_8));
        os.flush();

        clients.computeIfAbsent(userId, k -> new CopyOnWriteArrayList<>()).add(exchange);
    }

    public void push(int userId, Map<String, Object> payload) {
        List<HttpExchange> list = clients.get(userId);
        if (list == null || list.isEmpty()) {
            return;
        }
        String event = "event: notification\ndata: " + JsonUtils.toJson(payload) + "\n\n";
        byte[] bytes = event.getBytes(StandardCharsets.UTF_8);
        for (HttpExchange ex : list) {
            try {
                OutputStream os = ex.getResponseBody();
                os.write(bytes);
                os.flush();
            } catch (IOException e) {
                list.remove(ex);
                try { ex.close(); } catch (Exception ignored) {}
            }
        }
    }
}

