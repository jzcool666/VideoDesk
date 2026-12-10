// 在请求体被解析前检查 multipart 请求的方法。合法上传可以进入后续流程，不合适的读取请求提前结束。
package io.github.jzcool666.videodesk.config;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.Locale;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/** GET/HEAD never upload files. Reject before MVC invokes the Servlet multipart parser. */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class MultipartMethodFilter extends OncePerRequestFilter {
  @Override
  protected void doFilterInternal(
      HttpServletRequest request, HttpServletResponse response, FilterChain chain)
      throws ServletException, IOException {
    String type = request.getContentType();
    if (("GET".equals(request.getMethod()) || "HEAD".equals(request.getMethod()))
        && type != null
        && type.toLowerCase(Locale.ROOT).startsWith("multipart/")) {
      response.setStatus(415);
      return;
    }
    chain.doFilter(request, response);
  }
}
