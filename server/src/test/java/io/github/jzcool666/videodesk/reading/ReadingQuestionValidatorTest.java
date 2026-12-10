// 对照逐字引文、改写文字和画面观察，理解文字回答和画面回答各自允许哪些引用。
package io.github.jzcool666.videodesk.reading;

import static io.github.jzcool666.videodesk.reading.ReadingQuestionModels.*;
import static org.junit.jupiter.api.Assertions.*;
import java.util.List;
import org.junit.jupiter.api.Test;

class ReadingQuestionValidatorTest {
    ReadingQuestionValidator validator=new ReadingQuestionValidator();
    Snapshot source=new Snapshot("v","segment-0",0,60000,"ASR","This is literal source text.","What?");
    @Test void validatesLiteralCitationsAndMarksInsufficientAnswers(){
        assertEquals("answer",validator.validate(source,new Answer(" answer ",false,List.of(new Citation("literal source")))).answer());
        assertTrue(validator.validate(source,new Answer("无法确定",true,List.of())).insufficient());
    }
    @Test void rejectsUncitedOrRewrittenAnswersAndDuplicateCitations(){
        for(var citations:List.of(List.<Citation>of(),List.of(new Citation("rewritten source")),
                List.of(new Citation("source"),new Citation("source"))))
            assertThrows(IllegalArgumentException.class,()->validator.validate(source,new Answer("answer",false,citations)));
        assertThrows(IllegalArgumentException.class,()->validator.validate(source,new Answer("x".repeat(4001),true,List.of())));
    }
    @Test void visualObservationsCannotMasqueradeAsLiteralTranscriptCitations(){
        var frame=new Snapshot("v","segment-0",0,60000,"FRAME","","What?",new FrameIdentity(0,"managed/image.png",null,"a".repeat(64)));
        assertFalse(validator.validate(frame,new Answer("The image shows a chart.",false,List.of())).insufficient());
        assertThrows(IllegalArgumentException.class,()->validator.validate(frame,new Answer("text",false,List.of(new Citation("invented literal")))));
    }
}
