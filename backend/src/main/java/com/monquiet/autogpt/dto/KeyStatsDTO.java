package com.monquiet.autogpt.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Key 统计概览
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class KeyStatsDTO {

    /**
     * 总 Key 数量
     */
    private long total;

    /**
     * 可用数量
     */
    private long available;

    /**
     * 已使用数量
     */
    private long used;

    /**
     * 已废弃数量
     */
    private long revoked;
}
