// 用真实原句、近似改写和错误时间构造对照，验证引用成立需要同时满足文字、来源、时间条件。
package io.github.jzcool666.videodesk.analysis;


import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.jzcool666.videodesk.dto.AnalysisResult;
import io.github.jzcool666.videodesk.dto.VideoContext;
import java.util.List;
import org.junit.jupiter.api.Test;

class EvidenceVerificationServiceTest {

    private final EvidenceVerificationService service = new EvidenceVerificationService();

    @Test
    void rejectsUnknownSourcesEvenWhenTheyContainAValidSourceName() {
        for (String source : List.of("NOT_ASR", "OCR_GUESS", "ASR+WEB", "UNKNOWN_ASR_OCR")) {
            assertFalse(service.supported(context, new AnalysisResult.Evidence(
                    125_000, source, "前序遍历", "遍历")), source);
        }
    }

    @Test
    void acceptsOnlyDeclaredSourcesAndHonorsExclusiveSegmentEnd() {
        for (String source : List.of("ASR", "OCR", "ASR+OCR", "asr")) {
            assertTrue(service.supported(context, new AnalysisResult.Evidence(
                    120_000, source, "前序遍历", "遍历")), source);
            assertFalse(service.supported(context, new AnalysisResult.Evidence(
                    180_000, source, "前序遍历", "遍历")), source);
        }
    }
    private final VideoContext context = new VideoContext(
            "lesson.mp4",
            "总结课程",
            List.of(new VideoContext.VideoSegment(
                    120_000,
                    180_000,
                    "接下来讲解二叉树的前序遍历",
                    List.of("前序遍历：根节点、左子树、右子树"),
                    List.of("frame_000125.jpg"))));

    @Test
    void acceptsVerbatimEvidenceAtTheDeclaredTimestamp() {
        AnalysisResult.Evidence evidence = new AnalysisResult.Evidence(
                125_000, "OCR", "根节点、左子树、右子树", "前序遍历顺序");

        assertTrue(service.supported(context, evidence));
        assertTrue(service.supportsClaim(context, "前序遍历顺序", evidence));
    }

    @Test
    void rejectsTextThatOnlyLooksSimilarToTheSource() {
        AnalysisResult.Evidence evidence = new AnalysisResult.Evidence(
                125_000, "OCR", "根节点左子树不存在，因此应跳过", "前序遍历顺序");

        assertFalse(service.supported(context, evidence));
    }
}
