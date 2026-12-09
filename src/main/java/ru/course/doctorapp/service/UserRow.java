/*
 * ВНУТРЕННЯЯ МОДЕЛЬ: UserRow.
 */

package ru.course.doctorapp.service;

import ru.course.doctorapp.Role;

public record UserRow(long id, String email, String passwordHash, String fullName,
                          String phone, Role role, boolean active) {
    }
