package io.github.jzcool666.videodesk.research.search;

import io.github.jzcool666.videodesk.common.ErrorCode;
import io.github.jzcool666.videodesk.common.Result;
import io.github.jzcool666.videodesk.exception.BusinessException;
import io.github.jzcool666.videodesk.identity.AuthService;
import jakarta.validation.Valid;
import java.util.Set;
import java.util.concurrent.*;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/research/projects/{project}/search")
public class ProjectSearchController {
  private final ProjectSearchService service;
  private final Executor executor;
  private final Set<Long> running = ConcurrentHashMap.newKeySet();

  public ProjectSearchController(
      ProjectSearchService service, @Qualifier("projectSearchExecutor") Executor executor) {
    this.service = service;
    this.executor = executor;
  }

  @PostMapping
  public CompletableFuture<Result<ProjectSearchModels.Result>> search(
      @RequestAttribute(AuthService.REQUEST_USER_ID) Long user,
      @PathVariable long project,
      @Valid @RequestBody ProjectSearchModels.Query input) {
    if (!running.add(user)) throw new BusinessException(ErrorCode.CONFLICT, "已有项目检索在处理中，请等待完成后再试");
    try {
      return CompletableFuture.supplyAsync(
          () -> {
            try {
              return Result.ok(service.search(user, project, input));
            } finally {
              running.remove(user);
            }
          },
          executor);
    } catch (RejectedExecutionException full) {
      running.remove(user);
      throw new BusinessException(ErrorCode.SERVICE_UNAVAILABLE, "检索请求较多，请稍后再试");
    }
  }
}
