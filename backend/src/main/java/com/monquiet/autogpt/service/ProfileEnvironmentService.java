package com.monquiet.autogpt.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

@Service
public class ProfileEnvironmentService {

    @Value("${app.profile.base-dir:/opt/mmdeng-gpt/profiles}")
    private String profileBaseDir;

    @Value("${app.profile.backup-dir:/opt/mmdeng-gpt/profile-backups}")
    private String profileBackupDir;

    @Value("${app.profile.login-url:https://chatgpt.com/}")
    private String loginUrl;

    @Value("${app.profile.launch-mode:WEB_ONLY}")
    private String launchMode;

    public String buildProfilePath(Long accountId) {
        return Path.of(profileBaseDir, "account-" + accountId).toString();
    }

    public void ensureProfileDirectory(String profilePath) {
        try {
            Files.createDirectories(Path.of(profilePath));
        } catch (IOException e) {
            throw new IllegalArgumentException("创建 profile 目录失败: " + e.getMessage());
        }
    }

    public String resetProfileDirectory(String profilePath) {
        try {
            Path profileDir = Path.of(profilePath);
            Path backupRoot = Path.of(profileBackupDir);
            Files.createDirectories(backupRoot);
            if (Files.exists(profileDir)) {
                String suffix = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMddHHmmss"));
                Path backupPath = backupRoot.resolve(profileDir.getFileName().toString() + "-" + suffix);
                Files.move(profileDir, backupPath, StandardCopyOption.REPLACE_EXISTING);
            }
            Files.createDirectories(profileDir);
            return profileDir.toString();
        } catch (IOException e) {
            throw new IllegalArgumentException("重置 profile 目录失败: " + e.getMessage());
        }
    }

    public String getLoginUrl() {
        return loginUrl;
    }

    public String getLaunchMode() {
        return launchMode;
    }

    public boolean isLaunchSupported() {
        return !"WEB_ONLY".equalsIgnoreCase(launchMode);
    }
}
