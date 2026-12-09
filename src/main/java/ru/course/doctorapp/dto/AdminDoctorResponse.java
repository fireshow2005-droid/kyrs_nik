/*
 * DTO: AdminDoctorResponse — Карточка врача для админки, включая active.
 */

package ru.course.doctorapp.dto;

public record AdminDoctorResponse(long id,
            String fullName,
            String email,
            String phone,
            long specialtyId,
            String specialtyName,
            int experienceYears,
            String bio,
            String photoUrl,
            boolean active) {
}
