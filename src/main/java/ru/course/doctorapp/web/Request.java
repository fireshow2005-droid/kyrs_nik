/*
 * HTTP-ЗАПРОС: путь, query, заголовки, cookie, тело.
 */

package ru.course.doctorapp.web;

import com.sun.net.httpserver.HttpExchange;
import ru.course.doctorapp.session.Sessions;

import java.io.IOException;
import java.io.InputStream;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
public final class Request {

        private final String method;

        private final String path;

        private final Map<String, String> query;

        private final Map<String, String> headers;

        private final Map<String, String> cookies;

        private final byte[] body;

        private Map<String, String> pathParams = Map.of();

        private Sessions.User user;

        private Request(
                String method,
                String path,
                Map<String, String> query,
                Map<String, String> headers,
                Map<String, String> cookies,
                byte[] body
        ) {
            this.method = method;
            this.path = path;
            this.query = query;
            this.headers = headers;
            this.cookies = cookies;
            this.body = body;
        }

        public String method() {
            return method;
        }

        public String path() {
            return path;
        }

        public String query(String name) {
            return query.get(name);
        }

        public String param(String name) {
            return pathParams.get(name);
        }

        public String cookie(String name) {
            return cookies.get(name);
        }

        public Sessions.User user() {
            return user;
        }

        public void pathParams(Map<String, String> values) {
            this.pathParams = values;
        }

        public void user(Sessions.User value) {
            this.user = value;
        }

        // Тело запроса -> DTO через Jackson.
        public <T> T json(Class<T> type) {
            try {
                if (body.length == 0) {
                    return null;
                }
                return Json.MAPPER.readValue(body, type);
            } catch (IOException exception) {
                throw new ApiException(400, "VALIDATION_ERROR", "Некорректный JSON в теле запроса");
            }
        }
    // Разбирает HttpExchange в Request.
    public static Request readRequest(HttpExchange exchange) throws IOException {
        String path = exchange.getRequestURI().getPath();

        if (path.length() > 1 && path.endsWith("/")) {
            path = path.substring(0, path.length() - 1);
        }
        Map<String, String> query = parseQuery(exchange.getRequestURI().getRawQuery());
        Map<String, String> headers = new HashMap<>();
        exchange.getRequestHeaders().forEach((name, values) -> {
            if (!values.isEmpty()) {

                headers.put(name.toLowerCase(), values.get(0));
            }
        });
        Map<String, String> cookies = parseCookies(headers.get("cookie"));
        byte[] body;
        try (InputStream stream = exchange.getRequestBody()) {

            body = stream.readAllBytes();
        }
        return new Request(exchange.getRequestMethod(), path, query, headers, cookies, body);
    }

    // Разбирает query string в Map.
    private static Map<String, String> parseQuery(String rawQuery) {
        Map<String, String> result = new HashMap<>();
        if (rawQuery == null || rawQuery.isBlank()) {
            return result;
        }
        for (String pair : rawQuery.split("&")) {
            String[] parts = pair.split("=", 2);
            result.put(decode(parts[0]), parts.length > 1 ? decode(parts[1]) : "");
        }
        return result;
    }

    // Разбирает заголовок Cookie.
    private static Map<String, String> parseCookies(String header) {
        Map<String, String> result = new HashMap<>();
        if (header == null || header.isBlank()) {
            return result;
        }
        for (String pair : header.split(";")) {
            String[] parts = pair.trim().split("=", 2);
            if (parts.length == 2) {
                result.put(parts[0], parts[1]);
            }
        }
        return result;
    }

    private static String decode(String value) {
        return URLDecoder.decode(value, StandardCharsets.UTF_8);
    }
}