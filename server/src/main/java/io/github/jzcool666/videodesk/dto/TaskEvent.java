package io.github.jzcool666.videodesk.dto;

public record TaskEvent(TaskStatus.State state, String result, String message, TaskStage stage, TaskTiming timing) {

    public static TaskEvent of(TaskStatus status, TaskStage stage) {
        return new TaskEvent(status.state(), status.result(), status.message(), stage, status.timing());
    }

    public boolean terminal() {
        return state == TaskStatus.State.COMPLETED || state == TaskStatus.State.FAILED;
    }
}
