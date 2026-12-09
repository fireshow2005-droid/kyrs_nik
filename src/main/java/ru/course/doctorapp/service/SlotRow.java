/*
 * ВНУТРЕННЯЯ МОДЕЛЬ: SlotRow.
 */

package ru.course.doctorapp.service;

record SlotRow(long id, long doctorId, String startsAt, String endsAt, boolean booked) {
    }
