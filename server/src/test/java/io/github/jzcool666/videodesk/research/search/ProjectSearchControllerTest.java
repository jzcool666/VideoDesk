// 模拟同一用户重复检索和线程池拒绝任务，检查请求结束后账户占用能否释放。
package io.github.jzcool666.videodesk.research.search;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import io.github.jzcool666.videodesk.common.ErrorCode;
import io.github.jzcool666.videodesk.controller.ApiExceptionHandler;
import io.github.jzcool666.videodesk.exception.BusinessException;
import io.github.jzcool666.videodesk.identity.AuthService;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

class ProjectSearchControllerTest {
  @Test
  void duplicateInFlightRequestIsRejectedAndFailureReleasesAccountSlot() {
    var service = mock(ProjectSearchService.class);
    var queued = new ArrayDeque<Runnable>();
    var controller = new ProjectSearchController(service, queued::add);
    var input = new ProjectSearchModels.Query("Orion", List.of(1L));
    when(service.search(2, 1, input)).thenThrow(new IllegalArgumentException("fixture failure"));
    var first = controller.search(2L, 1, input);
    assertEquals(
        ErrorCode.CONFLICT,
        assertThrows(BusinessException.class, () -> controller.search(2L, 1, input)).errorCode());
    queued.removeFirst().run();
    assertTrue(first.isCompletedExceptionally());
    assertDoesNotThrow(() -> controller.search(2L, 1, input));
  }

  @Test
  void executorRejectionNeverLeaksTheAccountSlot() {
    var controller =
        new ProjectSearchController(
            mock(ProjectSearchService.class),
            r -> {
              throw new RejectedExecutionException();
            });
    for (int i = 0; i < 2; i++)
      assertEquals(
          ErrorCode.SERVICE_UNAVAILABLE,
          assertThrows(
                  BusinessException.class,
                  () ->
                      controller.search(2L, 1, new ProjectSearchModels.Query("Orion", List.of(1L))))
              .errorCode());
  }

  @Test
  void invalidScopeAndBlankQueriesRejectedAtHttpBoundary() throws Exception {
    var service = mock(ProjectSearchService.class);
    var mvc =
        MockMvcBuilders.standaloneSetup(new ProjectSearchController(service, Runnable::run))
            .setControllerAdvice(new ApiExceptionHandler())
            .build();
    for (String input :
        List.of(
            "{}",
            "{\"query\":\" \",\"mediaIds\":[1]}",
            "{\"query\":\"Orion\",\"mediaIds\":[]}",
            "{\"query\":\"Orion\",\"mediaIds\":[1,2,3,4,5,6]}",
            "{\"query\":\"Orion\",\"mediaIds\":[null]}",
            "{\"query\":\"Orion\",\"mediaIds\":[-1]}"))
      mvc.perform(
              post("/research/projects/1/search")
                  .requestAttr(AuthService.REQUEST_USER_ID, 2L)
                  .contentType("application/json")
                  .content(input))
          .andExpect(status().isBadRequest());
    verifyNoInteractions(service);
  }
}
