/*
 * ФУНКЦИОНАЛЬНЫЙ ИНТЕРФЕЙС: работа внутри транзакции.
 */

package ru.course.doctorapp.db;

@FunctionalInterface
public interface Work<T> {
    T run() throws Exception;
}
