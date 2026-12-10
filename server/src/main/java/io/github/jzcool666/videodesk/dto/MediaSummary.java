// 媒体列表的一行数据。网页可以显示用户改过的标题，原文件名仍保留，具体选择规则在 displayTitle。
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
