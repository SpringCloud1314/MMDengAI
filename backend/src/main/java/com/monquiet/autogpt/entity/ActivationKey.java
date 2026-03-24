package com.monquiet.autogpt.entity;

import com.baomidou.mybatisplus.annotation.*;
import lombok.*;
import java.time.LocalDateTime;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
@TableName("activation_key")
public class ActivationKey {

    @TableId(type = IdType.AUTO)
    private Long id;

    /**
     * Key 值
     */
    private String keyValue;

    /**
     * 创建此 Key 的管理员 ID
     */
    private Long createdBy;

    /**
     * 分配给(备注)
     */
    private String assignedTo;

    /**
     * 使用此 Key 的用户 ID
     */
    private Long usedBy;

    /**
     * 状态: 0已使用 1可用 2已废弃
     */
    private Integer status;

    /**
     * 使用时间
     */
    private LocalDateTime usedAt;

    /**
     * 过期时间
     */
    private LocalDateTime expiresAt;

    /**
     * 创建时间
     */
    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createdAt;
}
