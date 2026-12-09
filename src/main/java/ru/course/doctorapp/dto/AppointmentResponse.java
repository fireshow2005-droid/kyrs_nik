/*
 * DTO: AppointmentResponse — Запись с флагами доступных действий.
 */

package ru.course.doctorapp.dto;

public record AppointmentResponse(long id,
            long clientId,
            String clientName,
            long doctorId,
            String doctorName,
            String specialtyName,
            long slotId,
            String startsAt,
            String endsAt,
            String status,
            String statusTitle,
            String cancelReason,
            String createdAt,
            boolean canCancel,
            boolean canReschedule,
            boolean canComplete) {
}
