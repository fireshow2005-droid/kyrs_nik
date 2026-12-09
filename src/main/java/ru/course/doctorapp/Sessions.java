package ru.course.doctorapp;

/*
 * FILE: Sessions.java
 * ROLE: серверное хранилище сессий (замена HttpSession).
 * TECHNOLOGIES: SecureRandom, Base64 URL-safe, ConcurrentHashMap, Instant.
 * SECURITY: браузер получает только случайный токен; пользователь хранится на сервере.
 */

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

    /** Токен -> сессия; ConcurrentHashMap безопасен для параллельных запросов. */
    private final Map<String, Session> sessions = new ConcurrentHashMap<>();

    /** Криптостойкий генератор случайных байтов, а не Random. */
    private final SecureRandom random = new SecureRandom();

    /** Время жизни сессии в секундах; для проекта 3600. */
    private final long ttlSeconds;

    /**
     * @param ttlSeconds время жизни новой сессии
     */
    public Sessions(long ttlSeconds) {
        this.ttlSeconds = ttlSeconds;
    }

    /**
     * Создаёт криптостойкий токен и кладёт сессию в память.
     * Токен попадёт в cookie SESSION.
     */
    public String create(User user) {
        // 32 байта = 256 бит энтропии; подобрать токен перебором нереально.
        byte[] bytes = new byte[32];
        random.nextBytes(bytes);

        // URL-safe Base64 можно безопасно положить в cookie.
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);

        // TTL считается от текущего момента в секундах.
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
            // Токен неизвестен: возможно, logout или подделка.
            return null;
        }
        if (session.expiresAt() <= Instant.now().getEpochSecond()) {
            // Ленивая очистка: просроченную сессию удаляем при обращении.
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

    /** @return TTL, чтобы Api выставил такой же Max-Age у cookie */
    public long ttlSeconds() {
        return ttlSeconds;
    }
}
