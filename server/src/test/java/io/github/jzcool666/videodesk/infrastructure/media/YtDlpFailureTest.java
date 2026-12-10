// 给下载失败分类，检查网页能获得操作提示，同时保留底层日志与面向用户文案的边界。
package io.github.jzcool666.videodesk.infrastructure.media;


import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

class YtDlpFailureTest {
    @Test
    void supplierFailuresBecomeActionableMessagesWithoutExposingRawLogs() {
        assertTrue(YtDlpUtils.downloadFailure("HTTP Error 403; Fresh cookies are needed").contains("Cookie"));
        assertTrue(YtDlpUtils.downloadFailure("HTTP Error 412").contains("拒绝"));
        assertTrue(YtDlpUtils.downloadFailure("Got error: HTTP Error 567").contains("拒绝"));
        assertTrue(YtDlpUtils.downloadFailure("Unsupported URL: https://example.com/private").contains("暂不支持"));
        assertTrue(YtDlpUtils.downloadFailure("Requested format is not available").contains("格式"));
        assertTrue(YtDlpUtils.downloadFailure("Network is unreachable").contains("无法连接"));
        assertFalse(YtDlpUtils.downloadFailure("internal /sensitive/path and signed URL").contains("sensitive"));
    }
}
