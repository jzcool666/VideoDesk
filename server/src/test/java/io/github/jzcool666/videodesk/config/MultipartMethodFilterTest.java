// 用普通读请求、合法上传和携带 multipart 的读取请求走过滤器，比较它们是否能进入下一层。
package io.github.jzcool666.videodesk.config;

import static org.junit.jupiter.api.Assertions.*;

import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.*;

class MultipartMethodFilterTest {
  @Test
  void multipartReadMethodsAreRejectedBeforeAnyParserRuns() throws Exception {
    for (String method : new String[] {"GET", "HEAD"}) {
      var request = new MockHttpServletRequest(method, "/health");
      request.setContentType("Multipart/Form-Data; boundary=fixture");
      var response = new MockHttpServletResponse();
      var reached = new AtomicBoolean();
      new MultipartMethodFilter().doFilter(request, response, (r, s) -> reached.set(true));
      assertEquals(415, response.getStatus());
      assertFalse(reached.get());
    }
  }

  @Test
  void ordinaryReadsAndUploadsStillReachTheirNormalHandlers() throws Exception {
    for (String method : new String[] {"GET", "POST"}) {
      var request = new MockHttpServletRequest(method, "/media/upload");
      if (method.equals("POST")) request.setContentType("multipart/form-data; boundary=fixture");
      var reached = new AtomicBoolean();
      new MultipartMethodFilter()
          .doFilter(request, new MockHttpServletResponse(), (r, s) -> reached.set(true));
      assertTrue(reached.get());
    }
  }
}
