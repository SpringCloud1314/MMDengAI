package com.monquiet.autogpt.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.monquiet.autogpt.dto.RegistrationResult;
import com.monquiet.autogpt.dto.RegistrationTaskBatchStatusDTO;
import com.monquiet.autogpt.dto.RegistrationTaskStatusDTO;
import com.monquiet.autogpt.entity.RegistrationTask;
import com.monquiet.autogpt.entity.RegistrationTaskBatch;
import com.monquiet.autogpt.entity.UserConfig;
import com.monquiet.autogpt.mapper.RegistrationTaskMapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.stream.Collectors;

@Service
public class RegistrationTaskService {

    @Autowired
    private RegistrationTaskMapper registrationTaskMapper;

    @Autowired
    private QuotaService quotaService;

    @Autowired
    private WalletService walletService;

    @Autowired
    private RegistrationTaskBatchService registrationTaskBatchService;

    @Transactional(rollbackFor = Exception.class)
    public Long submit(Long userId, UserConfig config) {
        return submitBatch(userId, config, 1, false).get(0);
    }

    @Transactional(rollbackFor = Exception.class)
    public List<Long> submitBatch(Long userId, UserConfig config, int batchCount, boolean autoTeamCheckout) {
        if (batchCount <= 0) {
            throw new IllegalArgumentException("批量数量必须大于 0");
        }
        walletService.assertSufficientBalance(userId, batchCount * WalletService.EXECUTION_COST);
        quotaService.assertSufficientQuota(userId, batchCount);
        RegistrationTaskBatch batch = registrationTaskBatchService.createBatch(
                userId,
                batchCount,
                autoTeamCheckout,
                batchCount * WalletService.EXECUTION_COST
        );
        List<Long> taskIds = new ArrayList<>(batchCount);
        for (int i = 0; i < batchCount; i++) {
            RegistrationTask task = new RegistrationTask();
            task.setUserId(userId);
            task.setBatchId(batch.getId());
            task.setStatus("PENDING");
            registrationTaskMapper.insert(task);
            taskIds.add(task.getId());
            walletService.deductExecutionCredit(userId, task.getId());
        }
        quotaService.deductQuota(userId, batchCount);
        return taskIds;
    }

    public RegistrationTaskBatchStatusDTO getBatchStatus(Long userId, List<Long> taskIds) {
        List<RegistrationTaskStatusDTO> tasks = getStatuses(userId, taskIds);
        if (tasks.isEmpty()) {
            return null;
        }
        Long batchId = findBatchIdByTaskIds(userId, taskIds);
        if (batchId == null) {
            return RegistrationTaskBatchStatusDTO.builder()
                    .batchId(null)
                    .status("UNKNOWN")
                    .totalCount(tasks.size())
                    .autoTeamCheckout(false)
                    .totalCost(tasks.size() * WalletService.EXECUTION_COST)
                    .pendingCount((int) tasks.stream().filter(task -> "PENDING".equals(task.getStatus())).count())
                    .runningCount((int) tasks.stream().filter(task -> "RUNNING".equals(task.getStatus())).count())
                    .successCount((int) tasks.stream().filter(task -> "SUCCESS".equals(task.getStatus())).count())
                    .failedCount((int) tasks.stream().filter(task -> "FAILED".equals(task.getStatus())).count())
                    .taskIds(tasks.stream().map(RegistrationTaskStatusDTO::getId).collect(Collectors.toList()))
                    .tasks(tasks)
                    .build();
        }
        return registrationTaskBatchService.getBatchStatus(userId, batchId, tasks);
    }

    public List<RegistrationTaskStatusDTO> getStatuses(Long userId, List<Long> taskIds) {
        if (taskIds == null || taskIds.isEmpty()) {
            return Collections.emptyList();
        }
        LambdaQueryWrapper<RegistrationTask> query = new LambdaQueryWrapper<>();
        query.eq(RegistrationTask::getUserId, userId)
                .in(RegistrationTask::getId, taskIds)
                .orderByAsc(RegistrationTask::getId);
        return registrationTaskMapper.selectList(query)
                .stream()
                .map(this::toStatusDTO)
                .collect(Collectors.toList());
    }

    public Long findBatchIdByTaskIds(Long userId, List<Long> taskIds) {
        if (taskIds == null || taskIds.isEmpty()) {
            return null;
        }
        LambdaQueryWrapper<RegistrationTask> query = new LambdaQueryWrapper<>();
        query.eq(RegistrationTask::getUserId, userId)
                .in(RegistrationTask::getId, taskIds)
                .orderByAsc(RegistrationTask::getId)
                .last("LIMIT 1");
        RegistrationTask task = registrationTaskMapper.selectOne(query);
        return task != null ? task.getBatchId() : null;
    }

    public RegistrationTaskStatusDTO getStatus(Long userId, Long taskId) {
        LambdaQueryWrapper<RegistrationTask> query = new LambdaQueryWrapper<>();
        query.eq(RegistrationTask::getId, taskId)
                .eq(RegistrationTask::getUserId, userId);
        RegistrationTask task = registrationTaskMapper.selectOne(query);
        if (task == null) {
            return null;
        }
        return toStatusDTO(task);
    }

    private RegistrationTaskStatusDTO toStatusDTO(RegistrationTask task) {
        if (task == null) {
            return null;
        }
        return RegistrationTaskStatusDTO.builder()
                .id(task.getId())
                .status(task.getStatus())
                .email(task.getEmail())
                .errorMessage(task.getErrorMessage())
                .accountRecordId(task.getAccountRecordId())
                .registrationLogId(task.getRegistrationLogId())
                .durationMs(task.getDurationMs())
                .teamCheckoutUrl(task.getTeamCheckoutUrl())
                .teamCheckoutError(task.getTeamCheckoutError())
                .createdAt(task.getCreatedAt())
                .startedAt(task.getStartedAt())
                .finishedAt(task.getFinishedAt())
                .build();
    }

    public void markRunning(Long taskId) {
        updateStatus(taskId, "RUNNING", null, null, null);
    }

    public void markSuccess(Long taskId, RegistrationResult result, long durationMs) {
        updateStatus(taskId, "SUCCESS", result, null, durationMs);
    }

    public void markFailed(Long taskId, String error, long durationMs, RegistrationResult result) {
        updateStatus(taskId, "FAILED", result, error, durationMs);
    }

    private void updateStatus(Long taskId, String status, RegistrationResult result, String error, Long durationMs) {
        if (taskId == null) {
            return;
        }
        LambdaUpdateWrapper<RegistrationTask> update = new LambdaUpdateWrapper<>();
        update.eq(RegistrationTask::getId, taskId)
                .set(RegistrationTask::getStatus, status);

        if ("RUNNING".equals(status)) {
            update.set(RegistrationTask::getStartedAt, LocalDateTime.now());
        }

        if (result != null) {
            update.set(RegistrationTask::getEmail, result.getEmail())
                    .set(RegistrationTask::getAccountRecordId, result.getRecordId())
                    .set(RegistrationTask::getRegistrationLogId, result.getRegistrationLogId())
                    .set(RegistrationTask::getTeamCheckoutUrl, result.getTeamCheckoutUrl())
                    .set(RegistrationTask::getTeamCheckoutError, result.getTeamCheckoutError());
        }

        if (error != null) {
            update.set(RegistrationTask::getErrorMessage, error);
        }

        if ("SUCCESS".equals(status) || "FAILED".equals(status)) {
            update.set(RegistrationTask::getFinishedAt, LocalDateTime.now());
            if (durationMs != null) {
                update.set(RegistrationTask::getDurationMs, durationMs);
            }
        }

        registrationTaskMapper.update(null, update);
    }

    public void updateDuration(Long taskId, long durationMs) {
        LambdaUpdateWrapper<RegistrationTask> update = new LambdaUpdateWrapper<>();
        update.eq(RegistrationTask::getId, taskId)
                .set(RegistrationTask::getDurationMs, durationMs);
        registrationTaskMapper.update(null, update);
    }
}
