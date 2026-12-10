// 网页从这里查索引是否就绪，或明确要求重建。查询与提交分开，因此打开页面不会自动触发向量生成。
package io.github.jzcool666.videodesk.retrieval;

import io.github.jzcool666.videodesk.common.Result;
import io.github.jzcool666.videodesk.identity.AuthService;
import io.github.jzcool666.videodesk.media.MediaService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.util.Map;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
public class MediaIndexController {
  public record Rebuild(
      @NotNull
          @Pattern(
              regexp =
                  "[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}")
          String requestId,
      @NotNull @Pattern(regexp = "[0-9a-f]{64}") String expectedSourceVersion) {}

  private final MediaService media;
  private final MediaIndexService indexes;

  public MediaIndexController(MediaService media, MediaIndexService indexes) {
    this.media = media;
    this.indexes = indexes;
  }

  @GetMapping("/media/{id}/index")
  public Result<MediaIndexService.View> view(
      @PathVariable long id, @RequestAttribute(AuthService.REQUEST_USER_ID) Long user) {
    media.requireOwnedMedia(id, user);
    return Result.ok(indexes.view(id));
  }

  @PostMapping("/media/{id}/index/rebuild")
  public ResponseEntity<Result<Map<String, Object>>> rebuild(
      @PathVariable long id,
      @RequestAttribute(AuthService.REQUEST_USER_ID) Long user,
      @Valid @RequestBody Rebuild input) {
    media.requireOwnedMedia(id, user);
    return ResponseEntity.accepted()
        .body(
            Result.ok(indexes.submit(user, id, input.requestId(), input.expectedSourceVersion())));
  }
}
