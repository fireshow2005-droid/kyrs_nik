/*
 * ФУНКЦИОНАЛЬНЫЙ ИНТЕРФЕЙС ОБРАБОТЧИКА.
 */

package ru.course.doctorapp.web;

import java.util.Map;
public interface Handler {
        void handle(Request request, Response response) throws Exception;
    }
