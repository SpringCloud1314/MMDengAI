package com.monquiet.autogpt.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.monquiet.autogpt.entity.TokenRefreshLog;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface TokenRefreshLogMapper extends BaseMapper<TokenRefreshLog> {
}
