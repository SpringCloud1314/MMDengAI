package com.monquiet.autogpt.controller;

import com.monquiet.autogpt.dto.RegistrationTaskRequest;
import com.monquiet.autogpt.dto.RegistrationTaskBatchStatusDTO;
import com.monquiet.autogpt.dto.RegistrationTaskBatchSummaryDTO;
import com.monquiet.autogpt.dto.RegistrationTaskStatusDTO;
import com.monquiet.autogpt.dto.Result;
import com.monquiet.autogpt.entity.UserConfig;
import com.monquiet.autogpt.service.CurrentUserService;
import com.monquiet.autogpt.service.RegistrationTaskBatchService;
import com.monquiet.autogpt.service.RegistrationTaskRunner;
import com.monquiet.autogpt.service.RegistrationTaskService;
import com.monquiet.autogpt.service.UserConfigService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.*;

import java.util.HashMap;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@RestController
@RequestMapping("/api/register/tasks")
public class RegistrationTaskController {

    @Autowired
    private RegistrationTaskService registrationTaskService;

    @Autowired
    private RegistrationTaskRunner registrationTaskRunner;

    @Autowired
    private RegistrationTaskBatchService registrationTaskBatchService;

    @Autowired
    private UserConfigService userConfigService;

    @Autowired
    private CurrentUserService currentUserService;
    @PostMapping
    public Result<Map<String, Object>> submitTask(@RequestBody @jakarta.validation.Valid RegistrationTaskRequest request) {
        Long userId = currentUserService.getRequiredUserId();
        UserConfig config = userConfigService.requireEffectiveConfig(userId);
        int batchCount = request.getBatchCount() == null ? 1 : request.getBatchCount();
        if (batchCount <= 0 || batchCount >= 50) {
            return Result.fail(400, "批量数量必须是大于 0 且小于 50 的正整数");
        }
        boolean autoTeamCheckout = Boolean.TRUE.equals(request.getAutoTeamCheckout());
        List<Long> taskIds = registrationTaskService.submitBatch(userId, config, batchCount, autoTeamCheckout);
        for (Long taskId : taskIds) {
            registrationTaskRunner.runTask(taskId, userId, autoTeamCheckout);
        }
        Map<String, Object> data = new HashMap<>();
        data.put("taskId", taskIds.get(0));
        data.put("taskIds", taskIds);
        data.put("batchCount", batchCount);
        data.put("batchId", registrationTaskService.findBatchIdByTaskIds(userId, taskIds));
        return Result.ok("任务已提交", data);
    }

    @GetMapping("/{id}")
    public Result<RegistrationTaskStatusDTO> getStatus(@PathVariable("id") Long id) {
        Long userId = currentUserService.getRequiredUserId();
        RegistrationTaskStatusDTO status = registrationTaskService.getStatus(userId, id);
        if (status == null) {
            return Result.fail(404, "任务不存在");
        }
        return Result.ok(status);
    }

    @GetMapping("/batch/status")
    public Result<RegistrationTaskBatchStatusDTO> getBatchStatus(@RequestParam("ids") String ids) {
        Long userId = currentUserService.getRequiredUserId();
        List<Long> taskIds = Arrays.stream(ids.split(","))
                .map(String::trim)
                .filter(value -> !value.isEmpty())
                .map(Long::parseLong)
                .distinct()
                .collect(Collectors.toList());
        if (taskIds.isEmpty()) {
            return Result.fail(400, "任务 ID 不能为空");
        }
        return Result.ok(registrationTaskService.getBatchStatus(userId, taskIds));
    }

    @GetMapping("/batches")
    public Result<List<RegistrationTaskBatchSummaryDTO>> listRecentBatches(
            @RequestParam(value = "limit", defaultValue = "8") int limit
    ) {
        Long userId = currentUserService.getRequiredUserId();
        return Result.ok(registrationTaskBatchService.listRecentBatches(userId, limit));
    }

    @GetMapping("/batches/{batchId}")
    public Result<RegistrationTaskBatchStatusDTO> getBatchDetail(@PathVariable("batchId") Long batchId) {
        Long userId = currentUserService.getRequiredUserId();
        RegistrationTaskBatchStatusDTO detail = registrationTaskBatchService.getBatchDetail(userId, batchId);
        if (detail == null) {
            return Result.fail(404, "批次不存在");
        }
        return Result.ok(detail);
    }
}
