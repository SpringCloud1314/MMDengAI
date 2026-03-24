package com.monquiet.autogpt.entity;

import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;

import java.time.LocalDate;
import java.time.LocalDateTime;

@Data
@TableName("user_quota")
public class UserQuota {
    @TableId(type = IdType.AUTO)
    private Long id;

    @TableField("user_id")
    private Long userId;

    @TableField("quota_date")
    private LocalDate quotaDate;

    @TableField("max_count")
    private Integer maxCount;

    @TableField("used_count")
    private Integer usedCount;

    @TableField("remaining_count")
    private Integer remainingCount;

    @TableField("bonus_count")
    private Integer bonusCount;

    @TableField(value = "created_at", fill = FieldFill.INSERT)
    private LocalDateTime createdAt;

    @TableField(value = "updated_at", fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updatedAt;
}
