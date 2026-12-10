// MyBatis-Plus 根据 FailedAnalysisTask 的映射提供通用增删改查。
// 失败任务的筛选和重跑逻辑在 FailedAnalysisTaskService。
package io.github.jzcool666.videodesk.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import io.github.jzcool666.videodesk.entity.FailedAnalysisTask;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface FailedAnalysisTaskMapper extends BaseMapper<FailedAnalysisTask> {
}
