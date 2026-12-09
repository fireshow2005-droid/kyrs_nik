/*
 * HTTP-ОТВЕТ: статус, заголовки, тело.
 */

package ru.course.doctorapp.web;

import com.sun.net.httpserver.HttpExchange;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
public final class Response {

        private int status = 200;

        private String contentType = "text/plain; charset=UTF-8";

        private byte[] body = new byte[0];

        private final Map<String, String> headers = new LinkedHashMap<>();

        public void status(int value) {
            status = value;
        }

        public void header(String name, String value) {
            headers.put(name, value);
        }

        // HttpOnly-cookie с TTL.
        public void cookie(String name, String value, long maxAgeSeconds) {
            header("Set-Cookie", name + "=" + value
                    + "; Path=/; HttpOnly; SameSite=Lax; Max-Age=" + maxAgeSeconds);
        }

        // DTO -> JSON через Jackson.
        public void json(Object value) {
            try {
                contentType = "application/json; charset=UTF-8";
                body = Json.MAPPER.writeValueAsBytes(value);
            } catch (IOException exception) {
                throw new IllegalStateException("Не удалось сериализовать JSON", exception);
            }
        }

        public void text(String value) {
            contentType = "text/plain; charset=UTF-8";
            body = value.getBytes(StandardCharsets.UTF_8);
        }

        public void html(String value) {
            contentType = "text/html; charset=UTF-8";
            body = value.getBytes(StandardCharsets.UTF_8);
        }

        public void redirect(String location) {
            status = 302;
            header("Location", location);
            body = new byte[0];
        }

        public void noContent() {
            status = 204;
            body = new byte[0];
        }

        public void bytes(byte[] value, String type) {
            contentType = type;
            body = value;
        }

        // Записывает статус, заголовки и тело.
        public void send(HttpExchange exchange) throws IOException {
            exchange.getResponseHeaders().set("Content-Type", contentType);
            for (Map.Entry<String, String> entry : headers.entrySet()) {
                exchange.getResponseHeaders().add(entry.getKey(), entry.getValue());
            }
            if (status == 204) {
                exchange.sendResponseHeaders(204, -1);
            } else {
                exchange.sendResponseHeaders(status, body.length);
                exchange.getResponseBody().write(body);
            }
            exchange.close();
        }
    }
