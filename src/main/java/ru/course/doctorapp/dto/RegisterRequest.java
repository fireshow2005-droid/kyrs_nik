/*
 * DTO: RegisterRequest — Тело регистрации клиента.
 */

package ru.course.doctorapp.dto;

public record RegisterRequest(String email, String password, String fullName, String phone) {
}
