// 受保护接口先经过 preHandle。
// 认证成功后沿请求属性传递用户 ID，后续 Controller 就能直接取得本次请求的身份。
package io.github.jzcool666.videodesk.identity;


import io.github.jzcool666.videodesk.common.ErrorCode;
import io.github.jzcool666.videodesk.common.Result;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.nio.charset.StandardCharsets;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

@Component
public class AuthInterceptor implements HandlerInterceptor {

    private final AuthService authService;
    private final ObjectMapper objectMapper;

    public AuthInterceptor(AuthService authService, ObjectMapper objectMapper) {
        this.authService = authService;
        this.objectMapper = objectMapper;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) throws Exception {
        if ("OPTIONS".equalsIgnoreCase(request.getMethod())) return true;
        try {
            // resolveUser 用 Bearer token 查 Redis 会话。成功后把 userId 放进本次请求，Controller 用 @RequestAttribute 取出。
            Long userId = authService.resolveUser(request.getHeader("Authorization"));
            request.setAttribute(AuthService.REQUEST_USER_ID, userId);
            return true;
        } catch (SecurityException e) {
            // preHandle 在 Controller 方法之前执行。这里直接写入 401 并返回 false，请求到此结束；
            // 前端收到与业务接口相同结构的 Result 错误响应。
            response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
            response.setCharacterEncoding(StandardCharsets.UTF_8.name());
            response.setContentType(MediaType.APPLICATION_JSON_VALUE);
            objectMapper.writeValue(
                    response.getWriter(),
                    Result.error(ErrorCode.UNAUTHORIZED, e.getMessage()));
            return false;
        }
    }
}
