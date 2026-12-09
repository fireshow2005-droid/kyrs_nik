/*
 * DTO: DoctorDocumentResponse — Документ врача: изображение или PDF.
 */

package ru.course.doctorapp.dto;

public record DoctorDocumentResponse(long id,
            String title,
            String type,
            String url,
            String previewUrl) {
}
