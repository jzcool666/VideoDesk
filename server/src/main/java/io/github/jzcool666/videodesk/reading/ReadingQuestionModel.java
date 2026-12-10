// 问答 Worker 依赖的模型接口。
// 输入是一次提问冻结的选区，实现类 TuringReadingQuestionModel 负责实际的 HTTP 调用。
package io.github.jzcool666.videodesk.reading;

public interface ReadingQuestionModel {
    ReadingQuestionModels.Generated answer(ReadingQuestionModels.Snapshot selection);
    class Failure extends RuntimeException {
        public Failure(String message) {super(message);}
    }
}
