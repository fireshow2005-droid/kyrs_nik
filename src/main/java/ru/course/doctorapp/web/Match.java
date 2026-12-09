/*
 * РЕЗУЛЬТАТ ПОИСКА МАРШРУТА.
 */

package ru.course.doctorapp.web;

import java.util.Map;
public record Match(Route route, Map<String, String> params) {
    }
