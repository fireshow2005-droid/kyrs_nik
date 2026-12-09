/*
 * ВНУТРЕННЯЯ МОДЕЛЬ: AppointmentRow.
 */

package ru.course.doctorapp.service;

record AppointmentRow(
            long id, long clientId, String clientName, long doctorId, String doctorName,
            String specialtyName, long slotId, String startsAt, String endsAt,
            String status, String cancelReason, String createdAt
    ) {
    }
