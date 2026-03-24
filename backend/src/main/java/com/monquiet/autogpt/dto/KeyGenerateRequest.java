package com.monquiet.autogpt.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 批量生成 Key 的请求参数
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class KeyGenerateRequest {

    /**
     * 生成数量, 1-50
     */
    @NotNull(message = "生成数量不能为空")
    @Min(value = 1, message = "最少生成 1 个")
    @Max(value = 50, message = "最多生成 50 个")
    private Integer count;

    /**
     * 分配给(备注信息), 可选
     */
    private String assignedTo;

    /**
     * 过期天数, 可选, 未填默认 1 天
     */
    @Min(value = 0, message = "过期天数不能为负数")
    private Integer expireDays;
}
