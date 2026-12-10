// 主题目录生成器的接口。
// 模型按片段组织主题，输出的引用仍需由 TopicOutlineValidator 对照原片段检查。
package io.github.jzcool666.videodesk.reading;

import static io.github.jzcool666.videodesk.reading.TopicOutlineModels.*;

public interface TopicOutlineModel {
    Generated generate(Snapshot snapshot);
    class Failure extends RuntimeException {
        public Failure(String message) {super(message);}
    }
}
