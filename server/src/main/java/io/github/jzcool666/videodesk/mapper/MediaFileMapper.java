// 媒体实体的 MyBatis-Plus 数据入口。
// MediaService 调用继承的查询和更新方法，所以接口本身很短。
package io.github.jzcool666.videodesk.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import io.github.jzcool666.videodesk.entity.MediaFile;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface MediaFileMapper extends BaseMapper<MediaFile> {

}
