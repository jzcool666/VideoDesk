// 读取处理情况和提交重新解析的入口。跟进 reparse，可以看到用户操作怎样变成持久化的处理任务。
package io.github.jzcool666.videodesk.parsing;

import io.github.jzcool666.videodesk.ai.AiQuotaService;
import io.github.jzcool666.videodesk.common.ErrorCode;
import io.github.jzcool666.videodesk.common.Result;
import io.github.jzcool666.videodesk.exception.BusinessException;
import io.github.jzcool666.videodesk.identity.AuthService;
import io.github.jzcool666.videodesk.media.MediaService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
public class MediaReparseController {
  private final MediaService media;
  private final TranscriptionJobs jobs;
  private final AiQuotaService quota;

  public MediaReparseController(MediaService media, TranscriptionJobs jobs, AiQuotaService quota) {
    this.media = media;
    this.jobs = jobs;
    this.quota = quota;
  }

  @GetMapping("/media/{id}/processing")
  public Result<TranscriptionJobs.ProcessingView> processing(
      @PathVariable long id, @RequestAttribute(AuthService.REQUEST_USER_ID) Long user) {
    media.requireOwnedMedia(id, user);
    return Result.ok(jobs.latestProcessing(id));
  }

  @PostMapping("/media/{id}/reparse")
  public ResponseEntity<Result<Void>> reparse(
      @PathVariable long id, @RequestAttribute(AuthService.REQUEST_USER_ID) Long user) {
    media.requireOwnedMedia(id, user);
    if (!jobs.queue(id, "REPARSE", () -> quota.requireAiQuota(user)))
      throw new BusinessException(ErrorCode.CONFLICT, "已有解析任务待处理");
    return ResponseEntity.accepted().body(Result.ok());
  }
}
