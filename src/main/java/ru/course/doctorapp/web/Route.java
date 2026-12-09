/*
 * МАРШРУТ: метод, шаблон, роль, обработчик.
 */

package ru.course.doctorapp.web;

import ru.course.doctorapp.Role;
public record Route(String method, String pattern, Role role, Handler handler) {
    }
