// AuthService 返回的校验结果。
// UserController 读取其中的状态和用户信息，再转换成网页使用的统一响应。
package io.github.jzcool666.videodesk.dto;

public record AuthResponse(int code, String msg, UserInfo userInfo, String token) {

    public record UserInfo(Long id, String username, String nickname, String avatar, String role) {
    }
}
