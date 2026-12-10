// 分析失败记录的数据库实体。
// 重跑需要用到原视频、动作、模式和目标；管理页面通过 FailedTaskView 读取摘要。
package io.github.jzcool666.videodesk.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("failed_analysis_tasks")
public class FailedAnalysisTask {

    @TableId(type = IdType.AUTO)
    private Long id;
    private Long mediaId;
    private String action;
    private String mode;
    private String contentHash;
    private String userGoal;
    private Integer attemptCount;
    private String errorType;
    private String errorMessage;
    private String status;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
