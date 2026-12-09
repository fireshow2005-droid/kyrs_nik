/*
 * ФАЙЛ: Role.java — роли доступа.
 * ЗНАЧЕНИЯ: CLIENT (клиент), DOCTOR (врач), ADMIN (администратор).
 * ЗАЧЕМ: не передавать роль произвольной строкой; parse() читает роль из БД.
 * ПОИСК: [ROLE]
 */

package ru.course.doctorapp;

public enum Role {

    CLIENT("Клиент"),

    DOCTOR("Врач"),

    ADMIN("Администратор");

    private final String title;

    Role(String title) {
        this.title = title;
    }

    public String title() {
        return title;
    }

    public static Role parse(String value) {

        return Role.valueOf(value.trim().toUpperCase());
    }
}
