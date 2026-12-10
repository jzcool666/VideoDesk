// 给识别结果提供真实时间、缺失时间或非法时间，观察后端何时能够生成可点击的语句区间。
package io.github.jzcool666.videodesk.infrastructure.model;

import static org.junit.jupiter.api.Assertions.*;

import com.alibaba.fastjson2.JSON;
import org.junit.jupiter.api.Test;

class AsrSegmentsTest {
    @Test void preservesRealProviderTimesAndDoesNotInventLegacyTimes(){
        assertTrue(AliyunAsrUtils.segments(JSON.parseObject("{\"text\":\"old\"}")).isEmpty());
        var cues=AliyunAsrUtils.segments(JSON.parseObject("{\"segments\":[{\"start\":1.25,\"end\":3.75,\"text\":\"中文原文\"}]}"));
        assertEquals(1250,cues.getFirst().startMs());assertEquals(3750,cues.getFirst().endMs());
    }
    @Test void rejectsInvalidTimeValuesInsteadOfCreatingClickableGuesses(){
        for(String cue:new String[]{"{\"text\":\"x\"}","{\"start\":-1,\"end\":1,\"text\":\"x\"}","{\"start\":2,\"end\":1,\"text\":\"x\"}","{\"start\":0,\"end\":100,\"text\":\"x\"}"})
            assertThrows(IllegalArgumentException.class,()->AliyunAsrUtils.segments(JSON.parseObject("{\"segments\":["+cue+"]}")));
    }
}
