// 以用户要求修订分析为例，对照 Mockito 的调用顺序看修订意图何时持久化、旧进度何时可替换。
package io.github.jzcool666.videodesk.analysis;


import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import io.github.jzcool666.videodesk.dto.AgentState;
import io.github.jzcool666.videodesk.dto.AnalysisMode;
import io.github.jzcool666.videodesk.dto.TaskStage;
import io.github.jzcool666.videodesk.repository.AgentCheckpointRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.data.redis.core.StringRedisTemplate;

class AgentCheckpointServiceTest {

    @Test
    void persistsRevisionBeforeReplacingGoalCheckpoints() {
        StringRedisTemplate redis = mock(StringRedisTemplate.class);
        AgentCheckpointRepository repository = mock(AgentCheckpointRepository.class);
        AgentCheckpointService service =
                new AgentCheckpointService(redis, new ObjectMapper(), repository);
        AgentState.AgentPlan plan = new AgentState.AgentPlan("重新审查", List.of("核验第一条结论"));

        service.stageRevision(7L, "审查视频", AnalysisMode.REVIEW, plan);

        ArgumentCaptor<Object> revision = ArgumentCaptor.forClass(Object.class);
        verify(repository).writeStandalone(
                eq(7L), anyString(), anyString(), eq("revision"),
                eq(TaskStage.REVISION_PENDING), revision.capture());
        when(repository.read(
                anyLong(), anyString(), anyString(), eq("revision"), any(Class.class)))
                .thenReturn(revision.getValue());

        when(repository.currentSourceVersion(7L)).thenReturn("source-1");
        assertTrue(service.beginStagedRevision(7L, "审查视频", AnalysisMode.REVIEW));
        verify(repository).deleteByPrefix(eq(7L), anyString());
        ArgumentCaptor<Object> savedPlan = ArgumentCaptor.forClass(Object.class);
        verify(repository).write(
                eq(7L), anyString(), anyString(), anyString(), eq("plan"),
                eq(TaskStage.PLAN_COMPLETED), savedPlan.capture());
        var payload = new ObjectMapper().valueToTree(savedPlan.getValue());
        org.junit.jupiter.api.Assertions.assertEquals("source-1",payload.get("sourceVersion").asText());
        org.junit.jupiter.api.Assertions.assertEquals(plan.tasks().getFirst(),payload.get("tasks").get(0).asText());
        verify(repository).writeStandalone(
                eq(7L), anyString(), anyString(), eq("revision"),
                eq(TaskStage.REVISION_APPLIED), any());
    }
}
