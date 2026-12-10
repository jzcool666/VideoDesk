// 推荐问题生成器的接口。
// 输入是从阅读材料里截取的来源快照，输出还要通过 SuggestionValidator 才能保存。
package io.github.jzcool666.videodesk.reading;

import static io.github.jzcool666.videodesk.reading.SuggestionModels.*;

public interface SuggestionModel {
    Generated generate(Snapshot snapshot);
    class Failure extends RuntimeException {
        public Failure(String message) {super(message);}
    }
}
