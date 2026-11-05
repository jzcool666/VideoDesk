package io.github.jzcool666.videodesk.dto;

import io.github.jzcool666.videodesk.entity.MediaFile;

import java.time.LocalDateTime;

public record MediaSummary(
        Long id,
        String filename,
        String status,
        String coverUrl,
        LocalDateTime uploadTime,
        String displayName
) {
    public MediaSummary(Long id, String filename, String status, String coverUrl, LocalDateTime uploadTime) {
        this(id, filename, status, coverUrl, uploadTime, null);
    }

    public String displayTitle() {
        return displayName == null || displayName.isBlank() ? filename : displayName;
    }
    public static MediaSummary from(MediaFile mediaFile) {
        return new MediaSummary(
                mediaFile.getId(),
                mediaFile.getFilename(),
                mediaFile.getStatus(),
                mediaFile.getCoverUrl(),
                mediaFile.getUploadTime(),
                mediaFile.getDisplayName());
    }
}
