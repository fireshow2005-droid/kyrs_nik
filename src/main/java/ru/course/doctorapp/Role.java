/*
 * FILE: Role.java | ROLE: CLIENT / DOCTOR / ADMIN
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
