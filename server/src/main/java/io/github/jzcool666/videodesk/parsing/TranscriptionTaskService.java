package io.github.jzcool666.videodesk.parsing;

import io.github.jzcool666.videodesk.dto.TaskStatus;
import io.github.jzcool666.videodesk.entity.MediaFile;
import org.springframework.stereotype.Service;

/** Existing controller/status contract backed by durable jobs. */
@Service
public class TranscriptionTaskService {
    private final TranscriptionJobs jobs;
    public TranscriptionTaskService(TranscriptionJobs jobs){this.jobs=jobs;}
    public boolean queue(Long id){return jobs.queue(id,"TRANSCRIBE");}
    public TaskStatus status(MediaFile media){return jobs.status(media);}
}
