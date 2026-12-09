/*
 * ВНУТРЕННЯЯ МОДЕЛЬ: ReviewRow.
 */

package ru.course.doctorapp.service;

record ReviewRow(
            long id, long appointmentId, long clientId, String clientName,
            long doctorId, String doctorName, String specialtyName, String startsAt,
            int rating, String comment, String status, String createdAt, String moderatedAt
    ) {
    }
