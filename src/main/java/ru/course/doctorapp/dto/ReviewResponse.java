/*
 * DTO: ReviewResponse — Полный отзыв для кабинетов и модерации.
 */

package ru.course.doctorapp.dto;

public record ReviewResponse(long id,
            long appointmentId,
            long clientId,
            String clientName,
            long doctorId,
            String doctorName,
            String specialtyName,
            String startsAt,
            int rating,
            String comment,
            String status,
            String statusTitle,
            String createdAt,
            String moderatedAt,
            boolean canEdit) {
}
