package com.monquiet.autogpt.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.monquiet.autogpt.entity.UserQuota;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface UserQuotaMapper extends BaseMapper<UserQuota> {
}
