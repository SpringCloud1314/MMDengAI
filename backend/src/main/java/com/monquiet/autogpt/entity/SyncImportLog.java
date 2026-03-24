package com.monquiet.autogpt.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("sync_import_log")
public class SyncImportLog {
    @TableId(type = IdType.AUTO)
    private Long id;

    private Long userId;

    private Integer importedCount;

    private Integer skippedCount;

    private Integer conflictCount;

    private String requestedEmails;

    private Integer importAll;

    private LocalDateTime createdAt;
}
