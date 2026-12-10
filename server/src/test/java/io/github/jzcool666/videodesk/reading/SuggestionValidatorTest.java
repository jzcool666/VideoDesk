// 给建议附上正确或错误的片段、来源类型和原文，检查模型生成的问题是否仍能追溯。
package io.github.jzcool666.videodesk.reading;
import static org.junit.jupiter.api.Assertions.*;
import static io.github.jzcool666.videodesk.reading.SuggestionModels.*;
import java.util.List;
import org.junit.jupiter.api.Test;
class SuggestionValidatorTest {
    SuggestionValidator validator=new SuggestionValidator();
    Snapshot input=new Snapshot(List.of(new Source("segment-0","ASR","学习中文有助于找工作"),new Source("subtitle-0","SUBTITLE","体验书法和茶艺")));
    @Test void keepsQuestionsBoundToLiteralTypeAndChapter(){
        var item=new Item("subtitle-0","SUBTITLE","书法和茶艺","体验了哪些文化活动？");
        assertEquals(List.of(item),validator.validate(input,new Draft(List.of(item))));
        for(var bad:List.of(new Item("segment-0","SUBTITLE","学习中文","为何学习中文？"),new Item("segment-9","ASR","学习中文","为什么？"),new Item("segment-0","ASR","虚构引文","为什么？")))
            assertThrows(IllegalArgumentException.class,()->validator.validate(input,new Draft(List.of(bad))));
    }
    @Test void rejectsDuplicateQuestionsUnboundedAndMissingDraft(){
        var item=new Item("segment-0","ASR","学习中文","为何学习中文？");
        assertThrows(IllegalArgumentException.class,()->validator.validate(input,new Draft(List.of(item,item))));
        assertThrows(IllegalArgumentException.class,()->validator.validate(input,new Draft(List.of(new Item("segment-0","ASR","学习中文","x".repeat(161))))));
        assertThrows(IllegalArgumentException.class,()->validator.validate(input,null));
    }
}
