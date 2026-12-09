/*
 * DTO: UpdateDoctorRequest — Тело изменения врача.
 */

package ru.course.doctorapp.dto;

public record UpdateDoctorRequest(String fullName,
            String phone,
            Long specialtyId,
            int experienceYears,
            String bio,
            String photoUrl,
            boolean active) {
}
