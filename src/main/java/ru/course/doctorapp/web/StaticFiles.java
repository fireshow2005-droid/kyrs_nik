/*
 * СТАТИКА: HTML/CSS/JS/PNG/PDF из classpath.
 */

package ru.course.doctorapp.web;

import java.io.IOException;
import java.io.InputStream;
public final class StaticFiles {
        private StaticFiles() {
        }
        // Отдаёт файл из classpath или false.
        public static boolean serve(String path, Response response) {
            String file = "/".equals(path) ? "/index.html" : path;
            if (file.contains("..") || file.contains("\\")) {
                return false;
            }
            try (InputStream stream = StaticFiles.class.getResourceAsStream("/static" + file)) {
                if (stream == null) {
                    return false;
                }
                response.bytes(stream.readAllBytes(), contentType(file));
                return true;
            } catch (IOException exception) {
                return false;
            }
        }

        private static String contentType(String file) {
            String lower = file.toLowerCase();
            if (lower.endsWith(".html")) return "text/html; charset=UTF-8";
            if (lower.endsWith(".css")) return "text/css; charset=UTF-8";
            if (lower.endsWith(".js")) return "text/javascript; charset=UTF-8";
            if (lower.endsWith(".json")) return "application/json; charset=UTF-8";
            if (lower.endsWith(".png")) return "image/png";
            if (lower.endsWith(".jpg") || lower.endsWith(".jpeg")) return "image/jpeg";
            if (lower.endsWith(".svg")) return "image/svg+xml";
            if (lower.endsWith(".pdf")) return "application/pdf";
            if (lower.endsWith(".ico")) return "image/x-icon";
            return "application/octet-stream";
        }
    }
