package io.github.jzcool666.videodesk.reading;

import static io.github.jzcool666.videodesk.reading.ReadingQuestionModels.*;
import java.util.HashSet;
import java.util.List;
import org.springframework.stereotype.Component;

@Component
public class ReadingQuestionValidator {
    public Answer validate(Snapshot selection, Answer answer) {
        if(answer==null || answer.answer()==null || answer.answer().isBlank() || answer.answer().length()>4000
                || answer.citations()==null || answer.citations().size()>4
                || (!"FRAME".equals(selection.source()) && !answer.insufficient() && answer.citations().isEmpty())
                || ("FRAME".equals(selection.source()) && (selection.frame()==null || !answer.citations().isEmpty())))
            throw new IllegalArgumentException("Invalid answer");
        var seen=new HashSet<String>();
        for(var citation:answer.citations()) {
            if(citation==null || citation.quote()==null || citation.quote().isBlank() || citation.quote().length()>2000
                    || !selection.quote().contains(citation.quote()) || !seen.add(citation.quote()))
                throw new IllegalArgumentException("Citation is outside the selection");
        }
        return new Answer(answer.answer().trim(),answer.insufficient(),List.copyOf(answer.citations()));
    }
}
