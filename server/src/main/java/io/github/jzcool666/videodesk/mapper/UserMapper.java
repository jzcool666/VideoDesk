package io.github.jzcool666.videodesk.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import io.github.jzcool666.videodesk.entity.User;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface UserMapper extends BaseMapper<User> {
    //MyBatis-Plus自动搞定增删改查
}
