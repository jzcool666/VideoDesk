// 一次进度推送的数据。state 表示整体状态，stage 表示具体步骤；前端据此更新进度并决定是否停止监听。
package io.github.jzcool666.videodesk.dto;

public record TaskEvent(TaskStatus.State state, String result, String message, TaskStage stage, TaskTiming timing) {

    public static TaskEvent of(TaskStatus status, TaskStage stage) {
        return new TaskEvent(status.state(), status.result(), status.message(), stage, status.timing());
    }

    public boolean terminal() {
        return state == TaskStatus.State.COMPLETED || state == TaskStatus.State.FAILED;
    }
}
