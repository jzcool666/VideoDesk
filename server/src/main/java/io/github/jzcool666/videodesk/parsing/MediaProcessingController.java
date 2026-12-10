// 网页从这里提交转写、读取状态或订阅事件。
// 异步任务执行见 TranscriptionJobs；音频下载使用独立的导出流程。
package io.github.jzcool666.videodesk.parsing;

import io.github.jzcool666.videodesk.common.ErrorCode;
import io.github.jzcool666.videodesk.common.Result;
import io.github.jzcool666.videodesk.dto.AnalysisMode;
import io.github.jzcool666.videodesk.dto.TaskEvent;
import io.github.jzcool666.videodesk.dto.TaskStage;
import io.github.jzcool666.videodesk.dto.TaskStatus;
import io.github.jzcool666.videodesk.entity.MediaFile;
import io.github.jzcool666.videodesk.exception.BusinessException;
import io.github.jzcool666.videodesk.identity.AuthService;
import io.github.jzcool666.videodesk.infrastructure.events.TaskEventService;
import io.github.jzcool666.videodesk.media.AudioExportService;
import io.github.jzcool666.videodesk.media.MediaService;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import org.springframework.web.servlet.mvc.method.annotation.StreamingResponseBody;

@RestController
@RequestMapping("/analysis")
public class MediaProcessingController {

    private static final Logger log = LoggerFactory.getLogger(MediaProcessingController.class);

    private final AudioExportService audioExportService;
    private final MediaService mediaService;
    private final TranscriptionTaskService transcriptionTaskService;
    private final TaskEventService taskEventService;

    public MediaProcessingController(AudioExportService audioExportService,
                                     MediaService mediaService,
                                     TranscriptionTaskService transcriptionTaskService,
                                     TaskEventService taskEventService) {
        this.audioExportService = audioExportService;
        this.mediaService = mediaService;
        this.transcriptionTaskService = transcriptionTaskService;
        this.taskEventService = taskEventService;
    }

    // 点击提取文字后，queue 登记任务，HTTP 请求即可返回。继续看 TranscriptionWorker.tick 如何领取任务，再跟到 TranscriptionJobs.process。
    @PostMapping("/transcribe")
    public ResponseEntity<Result<Void>> transcribe(
            @RequestParam Long id,
            @RequestAttribute(AuthService.REQUEST_USER_ID) Long userId) {
        mediaService.requireOwnedMedia(id, userId);
        if (!transcriptionTaskService.queue(id)) {
            throw new BusinessException(ErrorCode.CONFLICT, "文字提取任务正在处理中");
        }
        // 异步受理：202 Accepted，结果由 transcription-status / SSE 获取。
        return ResponseEntity.accepted().body(Result.ok());
    }

    @GetMapping("/transcription-status")
    public Result<TaskStatus> transcriptionStatus(
            @RequestParam Long id,
            @RequestAttribute(AuthService.REQUEST_USER_ID) Long userId) {
        MediaFile mediaFile = mediaService.requireOwnedMedia(id, userId);
        return Result.ok(transcriptionTaskService.status(mediaFile));
    }

    @GetMapping(value = "/transcription-events", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter transcriptionEvents(
            @RequestParam Long id,
            @RequestAttribute(AuthService.REQUEST_USER_ID) Long userId) {
        mediaService.requireOwnedMedia(id, userId);
        return taskEventService.subscribe(
                id,
                TaskEventService.TRANSCRIPTION,
                "",
                AnalysisMode.GENERAL,
                () -> TaskEvent.of(transcriptionTaskService.status(mediaService.requireOwnedMedia(id, userId)),
                        TaskStage.TRANSCRIPTION));
    }

    @GetMapping("/download")
    public ResponseEntity<StreamingResponseBody> download(
            @RequestParam Long id,
            @RequestAttribute(AuthService.REQUEST_USER_ID) Long userId) {
        MediaFile mediaFile = mediaService.requireOwnedMedia(id, userId);
        Path outputPath = audioExportService.exportMp3(mediaFile);

        StreamingResponseBody body = output -> {
            try {
                Files.copy(outputPath, output);
            } finally {
                Files.deleteIfExists(outputPath);
            }
        };
        String filename = mediaFile.getFilename() == null
                ? "audio.mp3"
                : mediaFile.getFilename().replaceAll("\\.[^.]+$", "") + ".mp3";
        String encodedName = URLEncoder.encode(filename, StandardCharsets.UTF_8);
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType("audio/mpeg"))
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename*=UTF-8''" + encodedName)
                .body(body);
    }
}
