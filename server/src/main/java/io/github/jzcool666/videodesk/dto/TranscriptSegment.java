// 一条带始末毫秒的原话。保存时间区间后，阅读页可以把一句文字定位回对应的视频位置。
package io.github.jzcool666.videodesk.dto;

public record TranscriptSegment(long startMs, long endMs, String text) {

    public TranscriptSegment {
        if (startMs < 0 || endMs <= startMs) throw new IllegalArgumentException("invalid transcript range");
        text = text == null ? "" : text.trim();
    }
}
