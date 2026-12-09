/*
 * DTO: UserResponse — Ответ с данными пользователя и ролью.
 */

package ru.course.doctorapp.dto;

public record UserResponse(long id,
            String email,
            String fullName,
            String phone,
            String role,
            String roleTitle) {
}
