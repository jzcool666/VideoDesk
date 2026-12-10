// 一次检索命中的候选证据，含来源、文本和时间范围；用户采纳后才会得到项目里的持久证据卡。
package io.github.jzcool666.videodesk.dto;

import java.util.List;

/** 用户可直接跳转和核验的视频证据。 */
public record VideoEvidenceHit(
        long startMs,
        long endMs,
        String source,
        String snippet,
        String transcript,
        List<String> ocrTexts
) {
    public VideoEvidenceHit {
        source = source == null ? "" : source;
        snippet = snippet == null ? "" : snippet;
        transcript = transcript == null ? "" : transcript;
        ocrTexts = ocrTexts == null ? List.of() : List.copyOf(ocrTexts);
    }
}
