// 给目录树插入不存在或不连续的片段，检查父子节点的范围能否由原始材料支撑。
package io.github.jzcool666.videodesk.reading;

import static io.github.jzcool666.videodesk.reading.TopicOutlineModels.*;
import static org.junit.jupiter.api.Assertions.*;
import java.util.List;
import org.junit.jupiter.api.Test;

class TopicOutlineValidatorTest {
    TopicOutlineValidator validator=new TopicOutlineValidator();
    Snapshot snapshot=new Snapshot(List.of(new Source("s0",0,60000,"purpose",List.of()),
            new Source("s1",60000,120000,"findings",List.of()),new Source("s2",120000,180000,"limits",List.of())));
    Topic leaf(String title,String...ids){return new Topic(title,List.of(ids),List.of());}
    @Test void derivesTimesFromRealSourcesAndKeepsMeaningfulNestedTitles() {
        var draft=new Draft(List.of(new Topic("研究设计",List.of("s0","s1"),List.of(leaf("样本与方法","s0"),leaf("调查结果","s1"))),leaf("局限与建议","s2")));
        var nodes=validator.validate(snapshot,draft);
        assertEquals("研究设计",nodes.getFirst().title());assertEquals(120000,nodes.getFirst().endMs());
        assertEquals(60000,nodes.getFirst().children().get(1).startMs());
        assertEquals("topic-0-1",nodes.getFirst().children().get(1).id());
    }
    @Test void rejectsInventedIdsOmissionsAndParentsThatDoNotMatchChildren() {
        assertThrows(IllegalArgumentException.class,()->validator.validate(snapshot,new Draft(List.of(leaf("Unknown","invented")))));
        assertThrows(IllegalArgumentException.class,()->validator.validate(snapshot,new Draft(List.of(leaf("Missing","s0")))));
        var invalid=new Draft(List.of(new Topic("Wrong range",List.of("s0","s1","s2"),List.of(leaf("Only one","s0")))));
        assertThrows(IllegalArgumentException.class,()->validator.validate(snapshot,invalid));
    }
    @Test void rejectsSkippedRangesDeepNestingAndExcessiveTitles() {
        assertThrows(IllegalArgumentException.class,()->validator.validate(snapshot,new Draft(List.of(leaf("Skip","s0","s2"),leaf("Remaining","s1")))));
        Topic deep=leaf("Deep","s0","s1","s2");
        for(int i=0;i<3;i++)deep=new Topic("Level",List.of("s0","s1","s2"),List.of(deep));
        var draft=new Draft(List.of(deep));assertThrows(IllegalArgumentException.class,()->validator.validate(snapshot,draft));
        assertThrows(IllegalArgumentException.class,()->validator.validate(snapshot,new Draft(List.of(leaf("a".repeat(49),"s0","s1","s2")))));
        var tooManyRoots=java.util.stream.IntStream.range(0,9).mapToObj(i->leaf("Root "+i,"s0","s1","s2")).toList();
        assertThrows(IllegalArgumentException.class,()->validator.validate(snapshot,new Draft(tooManyRoots)));
        var children=java.util.stream.IntStream.range(0,5).mapToObj(i->leaf("Child "+i,"s0","s1","s2")).toList();
        var tooManyNodes=java.util.stream.IntStream.range(0,8).mapToObj(i->new Topic("Root "+i,List.of("s0","s1","s2"),children)).toList();
        assertThrows(IllegalArgumentException.class,()->validator.validate(snapshot,new Draft(tooManyNodes)));
    }
}
