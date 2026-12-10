// 生成的问题要能追溯到给模型的来源。核对返回条目时，同时查看来源编号和引用的原话。
package io.github.jzcool666.videodesk.reading;

import static io.github.jzcool666.videodesk.reading.SuggestionModels.*;
import java.util.*;
import org.springframework.stereotype.Component;

@Component
public class SuggestionValidator {
    public List<Item> validate(Snapshot source,Draft draft) {
        if(draft==null || draft.items()==null || draft.items().isEmpty() || draft.items().size()>6)throw new IllegalArgumentException();
        Set<String> questions=new HashSet<>();Map<String,Integer> counts=new HashMap<>();
        for(var item:draft.items()) {
            if(item==null || item.question()==null || item.question().isBlank() || item.question().length()>160
                    || !questions.add(item.question().strip()) || item.quote()==null || item.quote().isBlank() || item.quote().length()>3000
                    || source.sources().stream().noneMatch(s->s.chapterId().equals(item.chapterId()) && s.source().equals(item.source()) && s.quote().contains(item.quote()))
                    || counts.merge(item.chapterId()+":"+item.source(),1,Integer::sum)>2)throw new IllegalArgumentException();
        }
        return List.copyOf(draft.items());
    }
}
