package io.github.jzcool666.videodesk.dto;

public record AuthResponse(int code, String msg, UserInfo userInfo, String token) {

    public record UserInfo(Long id, String username, String nickname, String avatar, String role) {
    }
}
