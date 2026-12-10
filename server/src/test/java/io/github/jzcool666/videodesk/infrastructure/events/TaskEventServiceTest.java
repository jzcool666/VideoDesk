// 模拟订阅刚建立时完成事件就到达的竞态。先看初始快照，再看过期通知能否覆盖更新的状态。
package io.github.jzcool666.videodesk.infrastructure.events;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;

import io.github.jzcool666.videodesk.analysis.AnalysisTaskTimingService;
import io.github.jzcool666.videodesk.dto.AnalysisMode;
import io.github.jzcool666.videodesk.dto.TaskEvent;
import io.github.jzcool666.videodesk.dto.TaskStage;
import io.github.jzcool666.videodesk.dto.TaskStatus;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

class TaskEventServiceTest {
    @Test
    void liveEventsCarryTheSameDurableTimingAndFinishItAtCompletion() throws Exception {
        var timing=mock(AnalysisTaskTimingService.class);
        when(timing.current(7L,"goal",AnalysisMode.GENERAL)).thenReturn(new io.github.jzcool666.videodesk.dto.TaskTiming("same-run",1700000000000L,1700000090000L,90000));
        var events=new TaskEventService(mock(StringRedisTemplate.class),new ObjectMapper(),timing);
        var mvc=MockMvcBuilders.standaloneSetup(new EventController(events)).build();
        var result=mvc.perform(get("/events").param("mode","GENERAL")).andReturn();
        events.publishAnalysis(7L,"goal",TaskStatus.completed("done"),TaskStage.COMPLETED);
        mvc.perform(asyncDispatch(result));
        var body=result.getResponse().getContentAsString();
        assertTrue(body.contains("\"runId\":\"same-run\""));
        assertTrue(body.contains("\"elapsedMs\":90000"));
        verify(timing).finish(7L,"goal",AnalysisMode.GENERAL);
    }
    @Test
    void completionDuringInitialSnapshotIsDeliveredAndCannotBeOverwrittenByStaleSnapshot() throws Exception {
        TaskEventService events = new TaskEventService(mock(StringRedisTemplate.class), new ObjectMapper(), mock(AnalysisTaskTimingService.class));
        var mvc = MockMvcBuilders.standaloneSetup(new EventController(events)).build();
        MvcResult result = mvc.perform(get("/racing-events")).andReturn();
        mvc.perform(asyncDispatch(result));
        String body = result.getResponse().getContentAsString();
        assertTrue(body.contains("fresh completion"));
        assertFalse(body.contains("stale processing"));
    }

    @Test
    void completedSubscriberDoesNotRemoveAReopenedOrDifferentModeStream() throws Exception {
        TaskEventService events = new TaskEventService(mock(StringRedisTemplate.class), new ObjectMapper(), mock(AnalysisTaskTimingService.class));
        var mvc = MockMvcBuilders.standaloneSetup(new EventController(events)).build();
        MvcResult first = mvc.perform(get("/events").param("mode", "GENERAL")).andReturn();
        MvcResult learning = mvc.perform(get("/events").param("mode", "LEARNING")).andReturn();
        events.publishAnalysis(7L, "goal", AnalysisMode.GENERAL, TaskStatus.completed("first result"), TaskStage.COMPLETED);
        mvc.perform(asyncDispatch(first));
        assertFalse(learning.getResponse().getContentAsString().contains("first result"));

        MvcResult reopened = mvc.perform(get("/events").param("mode", "GENERAL")).andReturn();
        events.publishAnalysis(7L, "goal", AnalysisMode.GENERAL, TaskStatus.completed("second result"), TaskStage.COMPLETED);
        mvc.perform(asyncDispatch(reopened));
        assertTrue(reopened.getResponse().getContentAsString().contains("second result"));
        events.publishAnalysis(7L, "goal", AnalysisMode.LEARNING, TaskStatus.completed("learning result"), TaskStage.COMPLETED);
        mvc.perform(asyncDispatch(learning));
        assertTrue(learning.getResponse().getContentAsString().contains("learning result"));
    }

    @RestController
    static class EventController {
        private final TaskEventService events;
        EventController(TaskEventService events) { this.events = events; }
        @GetMapping(value = "/racing-events", produces = "text/event-stream")
        SseEmitter racingEvents() {
            return events.subscribe(7L, TaskEventService.ANALYSIS, "goal", AnalysisMode.GENERAL, () -> {
                events.publishAnalysis(7L, "goal", TaskStatus.completed("fresh completion"), TaskStage.COMPLETED);
                return TaskEvent.of(TaskStatus.of(TaskStatus.State.PROCESSING, "stale processing"), TaskStage.CONSUMING);
            });
        }
        @GetMapping(value = "/events", produces = "text/event-stream")
        SseEmitter events(@RequestParam AnalysisMode mode) {
            return events.subscribe(7L, TaskEventService.ANALYSIS, "goal", mode,
                    TaskStatus.of(TaskStatus.State.PROCESSING, "running"), TaskStage.CONSUMING);
        }
    }
}
