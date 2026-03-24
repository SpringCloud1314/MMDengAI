package com.monquiet.autogpt.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.monquiet.autogpt.entity.EmailVerificationCode;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface EmailVerificationCodeMapper extends BaseMapper<EmailVerificationCode> {
}
