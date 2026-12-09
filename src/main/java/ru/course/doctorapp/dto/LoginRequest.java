/*
 * DTO: LoginRequest — Тело входа: email и пароль.
 */

package ru.course.doctorapp.dto;

public record LoginRequest(String email, String password) {
}
