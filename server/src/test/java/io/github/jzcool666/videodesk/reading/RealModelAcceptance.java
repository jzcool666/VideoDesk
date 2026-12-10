// 真实模型的显式验收入口，使用构造的文字或图片检查供应商协议。读 main 可看到测试材料和调用范围。
package io.github.jzcool666.videodesk.reading;

import io.github.jzcool666.videodesk.research.ResearchModels;
import io.github.jzcool666.videodesk.research.report.DeepSeekReportModel;
import io.github.jzcool666.videodesk.research.report.ReportModels;
import io.github.jzcool666.videodesk.research.report.ReportValidator;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.file.*;
import java.time.LocalDateTime;
import java.util.*;

/**
 * Explicit opt-in adapter acceptance: three bounded requests with self-authored source material.
 */
public class RealModelAcceptance {
  public static void main(String[] arguments) throws Exception {
    boolean reportOnly = Arrays.asList(arguments).contains("--self-authored-report-fixture");
    if (!reportOnly && !Arrays.asList(arguments).contains("--self-authored-model-fixture"))
      throw new IllegalArgumentException("Explicit fixture flag required");
    var json = new ObjectMapper().findAndRegisterModules();
    String key = System.getenv("LLM_API_KEY");
    if (key == null || key.isBlank()) key = System.getenv("SILICONFLOW_API_KEY");
    if (key == null || key.isBlank())
      throw new IllegalStateException("Configured model credentials are required");
    String base = System.getenv("LLM_BASE_URL");
    if (base == null || base.isBlank()) base = System.getenv("SILICONFLOW_BASE_URL");
    if (base == null || base.isBlank())
      throw new IllegalStateException("Configured model endpoint is required");
    String model = System.getenv("LLM_MODEL");
    String quote = "每条研究结论都应保留来源，并由人核验。";
    byte[] image = Files.readAllBytes(Path.of("client/e2e/fixtures/frame.png"));
    var images =
        new ReadingFrameImages(null) {
          @Override
          public String dataUrl(ReadingQuestionModels.FrameIdentity frame) {
            return "data:image/png;base64," + Base64.getEncoder().encodeToString(image);
          }
        };
    var adapter = new TuringReadingQuestionModel(key, base, model, json, images);
    var outcomes = new ArrayList<Object>();
    int attempted = 0;
    try {
      if (!reportOnly) {
        var text =
            new ReadingQuestionModels.Snapshot(
                "a".repeat(64), "segment-0", 0, 60000, "ASR", quote, "研究结论需要保留什么，并由谁核验？");
        attempted++;
        var answer = adapter.answer(text);
        new ReadingQuestionValidator().validate(text, answer.answer());
        outcomes.add(
            Map.of(
                "kind",
                "text-question",
                "validated",
                true,
                "inputTokens",
                Objects.toString(answer.inputTokens(), "unknown"),
                "outputTokens",
                Objects.toString(answer.outputTokens(), "unknown")));
        var frame =
            new ReadingQuestionModels.Snapshot(
                "a".repeat(64),
                "segment-0",
                0,
                60000,
                "FRAME",
                "",
                "描述这张示例画面中可见的文字与布局。",
                new ReadingQuestionModels.FrameIdentity(0, "self-authored", 1250L, "fixture"));
        attempted++;
        var visual = adapter.answer(frame);
        new ReadingQuestionValidator().validate(frame, visual.answer());
        outcomes.add(
            Map.of(
                "kind",
                "single-frame-question",
                "validated",
                true,
                "inputTokens",
                Objects.toString(visual.inputTokens(), "unknown"),
                "outputTokens",
                Objects.toString(visual.outputTokens(), "unknown")));
      }
      var evidence =
          new ResearchModels.Evidence(
              1,
              1,
              1,
              0,
              60000,
              "ASR",
              quote,
              "fixture",
              "自制验收资料",
              "核验",
              true,
              1,
              LocalDateTime.of(2026, 11, 5, 0, 0));
      var snapshot =
          new ReportModels.Snapshot(
              1,
              "自制验收",
              "如何让研究结论可核验？",
              List.of(new ReportModels.FrozenEvidence(evidence, "videodesk-original.mp4")));
      attempted++;
      var report = new DeepSeekReportModel(key, base, model, json).generate(snapshot);
      new ReportValidator().validate(snapshot, report.draft());
      outcomes.add(
          Map.of(
              "kind",
              "frozen-report",
              "validated",
              true,
              "inputTokens",
              Objects.toString(report.inputTokens(), "unknown"),
              "outputTokens",
              Objects.toString(report.outputTokens(), "unknown")));
    } catch (Exception error) {
      outcomes.add(Map.of("kind", "failure", "type", error.getClass().getSimpleName()));
    }
    var result =
        Map.of(
            "attemptedRequests",
            attempted,
            "automaticRetries",
            0,
            "source",
            "self-authored text and image",
            "scope",
            "Direct production model adapters; not browser-to-database acceptance",
            "billing",
            "Provider usage is recorded; actual cost is not verified",
            "outcomes",
            outcomes);
    Path path =
        Path.of(
            reportOnly
                ? ".local/real-report-acceptance.json"
                : ".local/real-model-acceptance.json");
    Files.createDirectories(path.getParent());
    Files.writeString(path, json.writerWithDefaultPrettyPrinter().writeValueAsString(result));
    System.out.println(
        "Real model fixture: "
            + attempted
            + " requests, "
            + outcomes.stream().filter(o -> ((Map<?, ?>) o).containsKey("validated")).count()
            + " validated adapters; details in ignored result file");
  }
}
