package com.monquiet.autogpt.service;

import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.monquiet.autogpt.entity.RegistrationLog;
import com.monquiet.autogpt.mapper.RegistrationLogMapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

@Service
public class RegistrationLogService {

    @Autowired
    private RegistrationLogMapper registrationLogMapper;

    public Long start(Long userId) {
        RegistrationLog log = new RegistrationLog();
        log.setUserId(userId);
        log.setStage("INIT");
        log.setStatus("STARTED");
        registrationLogMapper.insert(log);
        return log.getId();
    }

    public void updateStage(Long logId, String stage, String email) {
        if (logId == null) {
            return;
        }
        LambdaUpdateWrapper<RegistrationLog> update = new LambdaUpdateWrapper<>();
        update.eq(RegistrationLog::getId, logId)
                .set(RegistrationLog::getStage, stage);
        if (email != null && !email.isBlank()) {
            update.set(RegistrationLog::getEmail, email);
        }
        registrationLogMapper.update(null, update);
    }

    public void markSuccess(Long logId, String stage, Long durationMs, String email) {
        if (logId == null) {
            return;
        }
        LambdaUpdateWrapper<RegistrationLog> update = new LambdaUpdateWrapper<>();
        update.eq(RegistrationLog::getId, logId)
                .set(RegistrationLog::getStatus, "SUCCESS")
                .set(RegistrationLog::getStage, stage)
                .set(RegistrationLog::getDurationMs, durationMs);
        if (email != null && !email.isBlank()) {
            update.set(RegistrationLog::getEmail, email);
        }
        registrationLogMapper.update(null, update);
    }

    public void markFailed(Long logId, String stage, String error, Long durationMs, String email) {
        if (logId == null) {
            return;
        }
        LambdaUpdateWrapper<RegistrationLog> update = new LambdaUpdateWrapper<>();
        update.eq(RegistrationLog::getId, logId)
                .set(RegistrationLog::getStatus, "FAILED")
                .set(RegistrationLog::getStage, stage)
                .set(RegistrationLog::getErrorMessage, error)
                .set(RegistrationLog::getDurationMs, durationMs);
        if (email != null && !email.isBlank()) {
            update.set(RegistrationLog::getEmail, email);
        }
        registrationLogMapper.update(null, update);
    }
}
