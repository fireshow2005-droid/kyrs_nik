/*
 * DTO: DoctorStatisticsResponse — Статистика конкретного врача.
 */

package ru.course.doctorapp.dto;

public record DoctorStatisticsResponse(long appointments,
            long booked,
            long cancelled,
            long completed,
            long approvedReviews,
            double averageRating) {
}
