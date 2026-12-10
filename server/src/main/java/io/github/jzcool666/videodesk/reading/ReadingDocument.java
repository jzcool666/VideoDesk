// 阅读页一次加载所需的数据。
// 每个 Chapter 带原话、画面文字、AI 解读和帧引用，前端用时间区间把它们对回播放器。
package io.github.jzcool666.videodesk.reading;

import io.github.jzcool666.videodesk.dto.AnalysisResult;
import io.github.jzcool666.videodesk.dto.MediaSummary;
import java.util.List;

/** Read-only projection; never a human-verified research report. */
public record ReadingDocument(MediaSummary media, String sourceVersion, String analysisGoal,
        AnalysisResult analysis, boolean automaticReviewPassed, String legacyAnalysis,
        List<Chapter> chapters, SubtitleService.Bundle subtitles) {
    public ReadingDocument(MediaSummary media,String sourceVersion,String analysisGoal,AnalysisResult analysis,boolean automaticReviewPassed,String legacyAnalysis,List<Chapter> chapters){
        this(media,sourceVersion,analysisGoal,analysis,automaticReviewPassed,legacyAnalysis,chapters,SubtitleService.Bundle.empty());
    }
    public record Chapter(String id, String title, long startMs, long endMs, String transcript,
            List<String> ocrTexts, List<AnalysisResult.Evidence> commentary, List<Frame> frames,List<io.github.jzcool666.videodesk.dto.TranscriptSegment> cues) {
        public Chapter(String id,String title,long start,long end,String transcript,List<String> ocr,List<AnalysisResult.Evidence> commentary,List<Frame> frames){this(id,title,start,end,transcript,ocr,commentary,frames,List.of());}
    }

    // Old checkpoints retain only a segment range, not an exact capture timestamp.
    public record Frame(int index, String label, Long timestampMs) {
        public Frame(int index,String label){this(index,label,null);}
    }
}
