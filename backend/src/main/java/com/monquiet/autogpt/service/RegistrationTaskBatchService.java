package com.monquiet.autogpt.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.monquiet.autogpt.dto.RegistrationTaskBatchStatusDTO;
import com.monquiet.autogpt.dto.RegistrationTaskBatchSummaryDTO;
import com.monquiet.autogpt.dto.RegistrationTaskStatusDTO;
import com.monquiet.autogpt.entity.RegistrationTask;
import com.monquiet.autogpt.entity.RegistrationTaskBatch;
import com.monquiet.autogpt.mapper.RegistrationTaskBatchMapper;
import com.monquiet.autogpt.mapper.RegistrationTaskMapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.util.CollectionUtils;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.stream.Collectors;

@Service
public class RegistrationTaskBatchService {

    @Autowired
    private RegistrationTaskBatchMapper registrationTaskBatchMapper;

    @Autowired
    private RegistrationTaskMapper registrationTaskMapper;

    public RegistrationTaskBatch createBatch(Long userId, int batchCount, boolean autoTeamCheckout, int totalCost) {
        RegistrationTaskBatch batch = new RegistrationTaskBatch();
        batch.setUserId(userId);
        batch.setBatchCount(batchCount);
        batch.setAutoTeamCheckout(autoTeamCheckout ? 1 : 0);
        batch.setTotalCost(totalCost);
        registrationTaskBatchMapper.insert(batch);
        return batch;
    }

    public RegistrationTaskBatchStatusDTO getBatchStatus(Long userId, Long batchId, List<RegistrationTaskStatusDTO> taskStatuses) {
        RegistrationTaskBatch batch = getOwnedBatch(userId, batchId);
        if (batch == null) {
            return null;
        }
        return buildBatchStatus(batch, taskStatuses);
    }

    public List<RegistrationTaskBatchSummaryDTO> listRecentBatches(Long userId, int limit) {
        int safeLimit = Math.max(1, Math.min(limit, 20));
        LambdaQueryWrapper<RegistrationTaskBatch> query = new LambdaQueryWrapper<>();
        query.eq(RegistrationTaskBatch::getUserId, userId)
                .gt(RegistrationTaskBatch::getBatchCount, 1)
                .orderByDesc(RegistrationTaskBatch::getCreatedAt)
                .last("LIMIT " + safeLimit);
        List<RegistrationTaskBatch> batches = registrationTaskBatchMapper.selectList(query);
        if (CollectionUtils.isEmpty(batches)) {
            return Collections.emptyList();
        }
        List<RegistrationTaskBatchSummaryDTO> result = new ArrayList<>(batches.size());
        for (RegistrationTaskBatch batch : batches) {
            List<RegistrationTaskStatusDTO> tasks = loadTaskStatuses(userId, batch.getId());
            RegistrationTaskBatchStatusDTO detail = buildBatchStatus(batch, tasks);
            result.add(RegistrationTaskBatchSummaryDTO.builder()
                    .batchId(detail.getBatchId())
                    .status(detail.getStatus())
                    .batchCount(detail.getTotalCount())
                    .autoTeamCheckout(detail.getAutoTeamCheckout())
                    .totalCost(detail.getTotalCost())
                    .pendingCount(detail.getPendingCount())
                    .runningCount(detail.getRunningCount())
                    .successCount(detail.getSuccessCount())
                    .failedCount(detail.getFailedCount())
                    .createdAt(detail.getCreatedAt())
                    .updatedAt(detail.getUpdatedAt())
                    .build());
        }
        return result;
    }

    public RegistrationTaskBatchStatusDTO getBatchDetail(Long userId, Long batchId) {
        RegistrationTaskBatch batch = getOwnedBatch(userId, batchId);
        if (batch == null) {
            return null;
        }
        return buildBatchStatus(batch, loadTaskStatuses(userId, batchId));
    }

    public RegistrationTaskBatchStatusDTO buildBatchStatus(RegistrationTaskBatch batch, List<RegistrationTaskStatusDTO> tasks) {
        List<RegistrationTaskStatusDTO> safeTasks = tasks != null ? tasks : Collections.emptyList();
        int pending = 0;
        int running = 0;
        int success = 0;
        int failed = 0;
        List<Long> taskIds = new ArrayList<>(safeTasks.size());
        for (RegistrationTaskStatusDTO task : safeTasks) {
            taskIds.add(task.getId());
            if ("PENDING".equals(task.getStatus())) {
                pending++;
            } else if ("RUNNING".equals(task.getStatus())) {
                running++;
            } else if ("SUCCESS".equals(task.getStatus())) {
                success++;
            } else if ("FAILED".equals(task.getStatus())) {
                failed++;
            }
        }

        String status;
        if (pending > 0 || running > 0) {
            status = "RUNNING";
        } else if (!safeTasks.isEmpty() && failed == safeTasks.size()) {
            status = "FAILED";
        } else if (!safeTasks.isEmpty() && success == safeTasks.size()) {
            status = "SUCCESS";
        } else if (!safeTasks.isEmpty()) {
            status = "PARTIAL_SUCCESS";
        } else {
            status = "PENDING";
        }

        return RegistrationTaskBatchStatusDTO.builder()
                .batchId(batch.getId())
                .status(status)
                .totalCount(batch.getBatchCount())
                .autoTeamCheckout(batch.getAutoTeamCheckout() != null && batch.getAutoTeamCheckout() == 1)
                .totalCost(batch.getTotalCost())
                .pendingCount(pending)
                .runningCount(running)
                .successCount(success)
                .failedCount(failed)
                .createdAt(batch.getCreatedAt())
                .updatedAt(batch.getUpdatedAt())
                .taskIds(taskIds)
                .tasks(safeTasks)
                .build();
    }

    private RegistrationTaskBatch getOwnedBatch(Long userId, Long batchId) {
        if (userId == null || batchId == null) {
            return null;
        }
        LambdaQueryWrapper<RegistrationTaskBatch> query = new LambdaQueryWrapper<>();
        query.eq(RegistrationTaskBatch::getId, batchId)
                .eq(RegistrationTaskBatch::getUserId, userId);
        return registrationTaskBatchMapper.selectOne(query);
    }

    private List<RegistrationTaskStatusDTO> loadTaskStatuses(Long userId, Long batchId) {
        if (userId == null || batchId == null) {
            return Collections.emptyList();
        }
        LambdaQueryWrapper<RegistrationTask> query = new LambdaQueryWrapper<>();
        query.eq(RegistrationTask::getUserId, userId)
                .eq(RegistrationTask::getBatchId, batchId)
                .orderByAsc(RegistrationTask::getId);
        return registrationTaskMapper.selectList(query)
                .stream()
                .map(task -> RegistrationTaskStatusDTO.builder()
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
                        .build())
                .collect(Collectors.toList());
    }
}
