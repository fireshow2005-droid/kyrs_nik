package ru.course.doctorapp;

import java.security.SecureRandom;
import java.time.Instant;
import java.util.Base64;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Сессии хранятся в памяти сервера. Браузер получает только случайный идентификатор.
 *
 * <p>Это замена HttpSession: сервер сам создаёт токен, хранит пользователя
 * в Map и проверяет TTL при каждом запросе.</p>
 */
public final class Sessions {

    /** Минимальные данные пользователя, которые нужно знать для проверки роли. */
    public record User(long id, String fullName, Role role) {
    }

    /** Внутренняя запись: кто вошёл и до какого времени действует токен. */
    private record Session(User user, long expiresAt) {
    }

    private final Map<String, Session> sessions = new ConcurrentHashMap<>();
    private final SecureRandom random = new SecureRandom();
    private final long ttlSeconds;

    public Sessions(long ttlSeconds) {
        this.ttlSeconds = ttlSeconds;
    }

    /**
     * Создаёт криптостойкий токен и кладёт сессию в память.
     * Токен попадёт в cookie SESSION.
     */
    public String create(User user) {
        byte[] bytes = new byte[32];
        random.nextBytes(bytes);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        sessions.put(token, new Session(user, Instant.now().getEpochSecond() + ttlSeconds));
        return token;
    }

    /**
     * Ищет активную сессию по токену. Просроченную запись удаляет
     * и возвращает null, чтобы Api ответил 401.
     */
    public User find(String token) {
        if (token == null || token.isBlank()) {
            return null;
        }
        Session session = sessions.get(token);
        if (session == null) {
            return null;
        }
        if (session.expiresAt() <= Instant.now().getEpochSecond()) {
            sessions.remove(token);
            return null;
        }
        return session.user();
    }

    /** Удаляет сессию при выходе или принудительном завершении. */
    public void remove(String token) {
        if (token != null) {
            sessions.remove(token);
        }
    }

    public long ttlSeconds() {
        return ttlSeconds;
    }
}
