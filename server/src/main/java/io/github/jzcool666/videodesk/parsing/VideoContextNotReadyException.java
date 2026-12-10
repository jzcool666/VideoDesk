// 需要视频上下文但材料还没准备好时抛出，由全局异常处理器转换为客户端可识别的冲突响应。
package io.github.jzcool666.videodesk.parsing;

public class VideoContextNotReadyException extends RuntimeException {

    public VideoContextNotReadyException() {
        super("视频内容尚未解析完成，请先完成一次 Video Agent 分析");
    }
}
