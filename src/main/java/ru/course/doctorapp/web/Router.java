/*
 * МАРШРУТИЗАЦИЯ: список Route и match().
 */

package ru.course.doctorapp.web;

import ru.course.doctorapp.Role;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
public final class Router {

        private final List<Route> routes = new ArrayList<>();

        // Регистрирует GET-маршрут.
        public void get(String pattern, Role role, Handler handler) {
            routes.add(new Route("GET", pattern, role, handler));
        }

        // Регистрирует POST-маршрут.
        public void post(String pattern, Role role, Handler handler) {
            routes.add(new Route("POST", pattern, role, handler));
        }

        // Регистрирует PUT-маршрут.
        public void put(String pattern, Role role, Handler handler) {
            routes.add(new Route("PUT", pattern, role, handler));
        }

        // Регистрирует DELETE-маршрут.
        public void delete(String pattern, Role role, Handler handler) {
            routes.add(new Route("DELETE", pattern, role, handler));
        }

        // Ищет первый подходящий маршрут.
        public Match match(String method, String path) {
            for (Route route : routes) {
                if (!route.method().equals(method)) {
                    continue;
                }
                Map<String, String> params = matchPath(route.pattern(), path);
                if (params != null) {
                    return new Match(route, params);
                }
            }
            return null;
        }

        private Map<String, String> matchPath(String pattern, String path) {
            String[] expected = pattern.split("/");
            String[] actual = path.split("/");
            if (expected.length != actual.length) {
                return null;
            }
            Map<String, String> params = new HashMap<>();
            for (int index = 0; index < expected.length; index += 1) {
                String part = expected[index];
                if (part.startsWith("{") && part.endsWith("}")) {
                    params.put(part.substring(1, part.length() - 1), actual[index]);
                } else if (!part.equals(actual[index])) {
                    return null;
                }
            }
            return params;
        }
    }
