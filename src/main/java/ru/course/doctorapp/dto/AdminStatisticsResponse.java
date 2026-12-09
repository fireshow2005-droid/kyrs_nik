/*
 * DTO: AdminStatisticsResponse — Статистика всей клиники.
 */

package ru.course.doctorapp.dto;

public record AdminStatisticsResponse(long users,
            long clients,
            long doctors,
            long appointments,
            long booked,
            long cancelled,
            long completed,
            long pendingReviews,
            long approvedReviews,
            double averageRating) {
}
