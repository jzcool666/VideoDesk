// 已有成功结果时又提交修订，页面应先看到新任务排队；读取计时也要按目标和模式定位。
package io.github.jzcool666.videodesk.analysis;


import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import io.github.jzcool666.videodesk.dto.AgentState;
import io.github.jzcool666.videodesk.dto.AnalysisMode;
import io.github.jzcool666.videodesk.dto.AnalysisResult;
import io.github.jzcool666.videodesk.dto.TaskStatus;
import io.github.jzcool666.videodesk.dto.TaskTiming;
import java.util.List;
import org.junit.jupiter.api.Test;

class AnalysisStatusServiceTest {
    @Test
    void statusRestoresThePersistedClockForItsExactMode() {
        var checkpoints=mock(AgentCheckpointService.class);
        var dispatch=mock(AnalysisDispatchService.class);
        var timing=mock(AnalysisTaskTimingService.class);
        var clock=new TaskTiming("run",1700000000000L,null,90000);
        when(dispatch.isActive(7L,"goal",AnalysisMode.LEARNING)).thenReturn(true);
        when(timing.current(7L,"goal",AnalysisMode.LEARNING)).thenReturn(clock);
        var status=new AnalysisStatusService(checkpoints,dispatch,timing).current(7L,"goal",AnalysisMode.LEARNING);
        assertSame(clock,status.timing());
        assertEquals(TaskStatus.State.QUEUED,status.state());
    }
    @Test
    void queuedRevisionDoesNotReturnOldCompletionButFailedDispatchKeepsOldResultReadable() {
        AgentCheckpointService checkpoints = mock(AgentCheckpointService.class);
        AnalysisDispatchService dispatch = mock(AnalysisDispatchService.class);
        AgentState previous = new AgentState("goal", null,
                new AnalysisResult("old", List.of("old result"), List.of(), List.of(), List.of()), null, 1);
        when(checkpoints.loadResult(7L, "goal", AnalysisMode.LEARNING)).thenReturn(previous);
        when(checkpoints.isRevisionPending(7L, "goal", AnalysisMode.LEARNING)).thenReturn(true);
        when(dispatch.isActive(7L, "goal", AnalysisMode.LEARNING)).thenReturn(true);
        AnalysisStatusService status = new AnalysisStatusService(checkpoints, dispatch, mock(AnalysisTaskTimingService.class));
        assertEquals(TaskStatus.State.QUEUED, status.current(7L, "goal", AnalysisMode.LEARNING).state());
        when(dispatch.isActive(7L, "goal", AnalysisMode.LEARNING)).thenReturn(false);
        assertEquals(TaskStatus.State.COMPLETED, status.current(7L, "goal", AnalysisMode.LEARNING).state());
    }
}
