// 验证接口调用的排队和状态查询确实接到持久任务层；同一媒体重复提交时可观察返回值的变化。
package io.github.jzcool666.videodesk.parsing;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import io.github.jzcool666.videodesk.dto.TaskStatus;
import io.github.jzcool666.videodesk.entity.MediaFile;
import org.junit.jupiter.api.Test;

class TranscriptionTaskServiceTest {
 @Test void acceptedAndDuplicateSubmissionUseDurableQueue(){
  var jobs=mock(TranscriptionJobs.class);when(jobs.queue(7L,"TRANSCRIBE")).thenReturn(true,false);
  var service=new TranscriptionTaskService(jobs);
  assertTrue(service.queue(7L));assertFalse(service.queue(7L));
  verify(jobs,times(2)).queue(7L,"TRANSCRIBE");
 }
 @Test void existingStatusContractUsesDurableJobState(){
  var jobs=mock(TranscriptionJobs.class);var file=new MediaFile();
  var failed=TaskStatus.of(TaskStatus.State.FAILED,"Interrupted; manual retry required");
  when(jobs.status(file)).thenReturn(failed);
  assertSame(failed,new TranscriptionTaskService(jobs).status(file));
 }
}
