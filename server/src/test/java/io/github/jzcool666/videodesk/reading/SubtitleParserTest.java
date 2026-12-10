// 从测试里的 SRT/VTT 文本读起，比较换行、字幕编号和毫秒时间的处理，再看哪些非法时间会报错。
package io.github.jzcool666.videodesk.reading;
import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.Test;
class SubtitleParserTest {
    SubtitleParser parser=new SubtitleParser();
    @Test void srtSupportsBomCrLfMultilineAndExactMilliseconds(){
        var cues=parser.parse("中文.srt","\ufeff1\r\n00:00:01,250 --> 00:00:03,500\r\n学习中文\r\n体验文化\r\n\r\n2\r\n00:00:04,000 --> 00:00:05,000\r\n第二句\r\n");
        assertEquals(2,cues.size());assertEquals(1250,cues.getFirst().startMs());assertEquals(3500,cues.getFirst().endMs());assertEquals("学习中文\n体验文化",cues.getFirst().text());
    }
    @Test void vttSupportsCueIdsSettingsAndCommentsWithoutExecutingMarkup(){
        var cues=parser.parse("sample.vtt","WEBVTT\n\nNOTE ignored\ncomment\n\ncue-a\n00:01.200 --> 00:02.800 align:start\n<script>text only</script>\n");
        assertEquals(1200,cues.getFirst().startMs());assertEquals("<script>text only</script>",cues.getFirst().text());
    }
    @Test void rejectsMalformedOrUnorderedRangesEmptyTextAndSizeBounds(){
        for(String text:new String[]{"1\n00:61:00,000 --> 00:62:00,000\nBad","1\n00:00:02,000 --> 00:00:01,000\nBad",
                "1\n00:00:01,000 --> 00:00:02,000\n", "1\n00:00:02,000 --> 00:00:03,000\nA\n\n2\n00:00:01,000 --> 00:00:02,000\nB", "x".repeat(500001)})
            assertThrows(IllegalArgumentException.class,()->parser.parse("test.srt",text));
        assertThrows(IllegalArgumentException.class,()->parser.parse("test.html","x"));
        assertThrows(IllegalArgumentException.class,()->parser.parse("test.vtt","00:01.000 --> 00:02.000\nX"));
    }
}
