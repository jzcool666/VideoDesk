// 阅读页的推荐问题以带出处的原话作为输入；快照保存这些来源，方便后台核验模型返回的建议。
package io.github.jzcool666.videodesk.reading;

import jakarta.validation.constraints.*;
import java.util.List;

public final class SuggestionModels {
    private SuggestionModels(){}
    public record Submit(@NotBlank @Pattern(regexp="[a-f0-9]{64}") String sourceVersion,boolean retry,@Min(0) @Max(3) int attempt){}
    public record Source(String chapterId,String source,String quote){}
    public record Snapshot(List<Source> sources){}
    public record Item(String chapterId,String source,String quote,String question){}
    public record Draft(List<Item> items){}
    public record View(Long id,String sourceVersion,String status,int attempt,String error,List<Item> items){
        public static View empty(String version){return new View(null,version,"NOT_STARTED",0,null,List.of());}
    }
    public record Row(long id,long mediaId,String sourceVersion,String status,int attempt,String snapshot,String result,String error,String leaseToken){}
    public record Generated(Draft draft,String model,Integer inputTokens,Integer outputTokens){}
}
