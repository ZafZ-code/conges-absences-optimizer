package server;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Gestionnaire de sessions en mémoire basé sur des jetons aléatoires.
 */
public class SessionManager {
    private final Map<String, Integer> sessions = new ConcurrentHashMap<>();

    public String createSession(int userId) {
        String token = UUID.randomUUID().toString();
        sessions.put(token, userId);
        return token;
    }

    public Integer getUserId(String token) {
        if (token == null || token.isBlank()) {
            return null;
        }
        return sessions.get(token.trim());
    }

    public void invalidate(String token) {
        if (token != null) {
            sessions.remove(token.trim());
        }
    }
}
