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

  @PostMapping("/media/{id}/reparse")
  public ResponseEntity<Result<Void>> reparse(
      @PathVariable long id, @RequestAttribute(AuthService.REQUEST_USER_ID) Long user) {
    media.requireOwnedMedia(id, user);
    if (!jobs.queue(id, "REPARSE", () -> quota.requireAiQuota(user)))
      throw new BusinessException(ErrorCode.CONFLICT, "已有解析任务待处理");
    return ResponseEntity.accepted().body(Result.ok());
  }
}
