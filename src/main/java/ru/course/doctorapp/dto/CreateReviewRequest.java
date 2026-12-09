/*
 * DTO: CreateReviewRequest — Тело отзыва: оценка и комментарий.
 */

package ru.course.doctorapp.dto;

public record CreateReviewRequest(int rating, String comment) {
}
