/*
 * DTO: PublicReviewResponse — Публичный отзыв без служебных полей.
 */

package ru.course.doctorapp.dto;

public record PublicReviewResponse(long id,
            String clientName,
            int rating,
            String comment,
            String createdAt) {
}
