// 将媒体转写相关调用转给分段识别流程。
// 阅读时跟进 SegmentedTranscriptionService 看音频准备和时间戳处理。
package io.github.jzcool666.videodesk.parsing;


import java.nio.file.Files;
import java.nio.file.Path;
import org.springframework.stereotype.Component;

@Component
public class VideoTranscriptionService {

    private final SegmentedTranscriptionService transcriptionService;

    public VideoTranscriptionService(SegmentedTranscriptionService transcriptionService) {
        this.transcriptionService = transcriptionService;
    }

    public String transcribe(String videoPath) {
        return processVideoToText(videoPath);
    }

    private String processVideoToText(String inputPath) {
        if (inputPath == null || inputPath.isBlank()) throw new IllegalArgumentException("视频路径为空");
        if (!inputPath.startsWith("http") && !Files.isRegularFile(Path.of(inputPath))) {
            throw new IllegalArgumentException("视频文件不存在");
        }

        return transcriptionService.transcribeToText(inputPath);
    }
}
