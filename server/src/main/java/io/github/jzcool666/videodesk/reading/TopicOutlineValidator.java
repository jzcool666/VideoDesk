package io.github.jzcool666.videodesk.reading;

import static io.github.jzcool666.videodesk.reading.TopicOutlineModels.*;
import java.util.*;
import org.springframework.stereotype.Component;

@Component
public class TopicOutlineValidator {
    public List<Node> validate(Snapshot snapshot, Draft draft) {
        if (snapshot == null || snapshot.sources() == null || snapshot.sources().isEmpty()
                || draft == null || draft.topics() == null || draft.topics().isEmpty() || draft.topics().size()>8)
            throw new IllegalArgumentException("Invalid outline roots");
        Map<String,Source> sources=new LinkedHashMap<>();
        snapshot.sources().forEach(s->sources.put(s.id(),s));
        int[] count={0};
        List<Node> roots=nodes(draft.topics(),sources,1,"topic",count);
        Set<String> covered=new HashSet<>();
        roots.forEach(n->covered.addAll(n.segmentIds()));
        if(!covered.equals(sources.keySet())) throw new IllegalArgumentException("Outline omits sources");
        return roots;
    }
    private List<Node> nodes(List<Topic> topics, Map<String,Source> sources, int depth, String path, int[] count) {
        if (depth>3 || topics.size()>8) throw new IllegalArgumentException("Outline too deep or wide");
        List<Node> result=new ArrayList<>();
        for(int i=0;i<topics.size();i++) {
            var topic=topics.get(i);
            if(++count[0]>40 || topic==null || topic.title()==null || topic.title().isBlank()
                    || topic.title().length()>48 || topic.title().codePoints().anyMatch(Character::isISOControl)
                    || topic.segmentIds()==null || topic.segmentIds().isEmpty())
                throw new IllegalArgumentException("Invalid topic");
            var refs=new HashSet<>(topic.segmentIds());
            if(refs.size()!=topic.segmentIds().size() || !sources.keySet().containsAll(refs))
                throw new IllegalArgumentException("Unknown or duplicate source");
            List<String> ordered=sources.keySet().stream().filter(refs::contains).toList();
            // Topics identify whole parsed segments; models cannot invent a precise timestamp.
            List<String> keys=new ArrayList<>(sources.keySet());
            if(keys.indexOf(ordered.getLast())-keys.indexOf(ordered.getFirst())+1!=ordered.size())
                throw new IllegalArgumentException("Non-contiguous topic range");
            String id=path+"-"+i;
            var children=topic.children()==null || topic.children().isEmpty() ? List.<Node>of()
                    : nodes(topic.children(),sources,depth+1,id,count);
            if(!children.isEmpty()) {
                Set<String> covered=new HashSet<>();
                children.forEach(n->covered.addAll(n.segmentIds()));
                if(!covered.equals(refs)) throw new IllegalArgumentException("Child range differs from parent");
            }
            long start=ordered.stream().map(sources::get).mapToLong(Source::startMs).min().orElseThrow();
            long end=ordered.stream().map(sources::get).mapToLong(Source::endMs).max().orElseThrow();
            result.add(new Node(id,topic.title().trim(),start,end,ordered,children));
        }
        result.sort(Comparator.comparingLong(Node::startMs));
        return List.copyOf(result);
    }
}
