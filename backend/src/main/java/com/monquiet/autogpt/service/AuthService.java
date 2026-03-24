package com.monquiet.autogpt.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.monquiet.autogpt.dto.AuthLinuxDoRequest;
import com.monquiet.autogpt.dto.AuthLoginRequest;
import com.monquiet.autogpt.dto.AuthRegisterRequest;
import com.monquiet.autogpt.dto.AuthResponse;
import com.monquiet.autogpt.dto.UserProfileDTO;
import com.monquiet.autogpt.entity.EmailVerificationCode;
import com.monquiet.autogpt.entity.SysUser;
import com.monquiet.autogpt.mapper.EmailVerificationCodeMapper;
import com.monquiet.autogpt.mapper.SysUserMapper;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.util.Locale;

@Service
public class AuthService {

    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    @Autowired
    private SysUserMapper sysUserMapper;

    @Autowired
    private EmailVerificationCodeMapper codeMapper;

    @Autowired
    private UserSessionService userSessionService;

    @Autowired
    private AuthMailService authMailService;

    private final BCryptPasswordEncoder passwordEncoder = new BCryptPasswordEncoder();

    @Value("${app.auth.debug-code:false}")
    private boolean debugCode;

    @Transactional
    public String sendCode(String email, String purpose, HttpServletRequest request) {
        String normalizedEmail = normalizeEmail(email);
        if (!StringUtils.hasText(normalizedEmail)) {
            throw new IllegalArgumentException("邮箱不能为空");
        }
        String normalizedPurpose = normalizePurpose(purpose);
        if ("REGISTER".equals(normalizedPurpose) && existsByEmail(normalizedEmail)) {
            throw new IllegalArgumentException("该邮箱已注册");
        }
        if ("LOGIN".equals(normalizedPurpose) && !existsByEmail(normalizedEmail)) {
            throw new IllegalArgumentException("该邮箱未注册");
        }
        LocalDateTime now = LocalDateTime.now();

        LambdaQueryWrapper<EmailVerificationCode> recentQuery = new LambdaQueryWrapper<>();
        recentQuery.eq(EmailVerificationCode::getEmail, normalizedEmail)
                .eq(EmailVerificationCode::getPurpose, normalizedPurpose)
                .orderByDesc(EmailVerificationCode::getCreatedAt)
                .last("LIMIT 1");
        EmailVerificationCode latest = codeMapper.selectOne(recentQuery);
        if (latest != null && latest.getCreatedAt() != null && latest.getCreatedAt().isAfter(now.minusSeconds(60))) {
            throw new IllegalArgumentException("验证码发送过于频繁，请稍后再试");
        }

        String code = String.format("%06d", SECURE_RANDOM.nextInt(1000000));
        EmailVerificationCode record = new EmailVerificationCode();
        record.setEmail(normalizedEmail);
        record.setPurpose(normalizedPurpose);
        record.setCode(code);
        record.setExpiresAt(now.plusMinutes(10));
        record.setRequestIp(request != null ? request.getRemoteAddr() : null);
        codeMapper.insert(record);

        if (authMailService.isConfigured()) {
            authMailService.sendVerificationCode(normalizedEmail, code, normalizedPurpose);
        } else if (!debugCode) {
            throw new IllegalStateException("邮件服务未配置，无法发送验证码");
        }

        return debugCode ? code : null;
    }

    public AuthResponse register(AuthRegisterRequest request, HttpServletRequest httpRequest) {
        String email = normalizeEmail(request.getEmail());
        if (existsByEmail(email)) {
            throw new IllegalArgumentException("该邮箱已注册");
        }
        verifyCode(email, request.getCode(), "REGISTER");

        SysUser user = new SysUser();
        user.setEmail(email);
        user.setUsername(buildDefaultUsername(email));
        user.setPasswordHash(passwordEncoder.encode(request.getPassword()));
        user.setEmailVerified(1);
        user.setProvider("EMAIL");
        user.setRole("USER");
        user.setStatus(1);
        sysUserMapper.insert(user);
        updateLastLogin(user.getId());

        String token = userSessionService.createSession(user.getId(), httpRequest);
        return AuthResponse.builder()
                .token(token)
                .user(buildProfile(user))
                .build();
    }

    public AuthResponse login(AuthLoginRequest request, HttpServletRequest httpRequest) {
        String email = normalizeEmail(request.getEmail());
        SysUser user = findByEmail(email);
        if (user == null || !StringUtils.hasText(user.getPasswordHash())) {
            throw new IllegalArgumentException("邮箱或密码错误");
        }
        if (user.getStatus() != null && user.getStatus() == 0) {
            throw new IllegalArgumentException("账号已被禁用");
        }
        if (!passwordEncoder.matches(request.getPassword(), user.getPasswordHash())) {
            throw new IllegalArgumentException("邮箱或密码错误");
        }
        updateLastLogin(user.getId());
        String token = userSessionService.createSession(user.getId(), httpRequest);
        return AuthResponse.builder()
                .token(token)
                .user(buildProfile(user))
                .build();
    }

    public AuthResponse loginWithLinuxDo(AuthLinuxDoRequest request, HttpServletRequest httpRequest) {
        String linuxDoId = request.getLinuxDoId().trim();
        LambdaQueryWrapper<SysUser> query = new LambdaQueryWrapper<>();
        query.eq(SysUser::getLinuxDoId, linuxDoId);
        SysUser user = sysUserMapper.selectOne(query);
        if (user == null) {
            user = new SysUser();
            user.setLinuxDoId(linuxDoId);
            user.setUsername(request.getUsername().trim());
            user.setAvatarUrl(trimOrNull(request.getAvatarUrl()));
            user.setProvider("LINUXDO");
            user.setRole("USER");
            user.setStatus(1);
            sysUserMapper.insert(user);
        } else {
            if (user.getStatus() != null && user.getStatus() == 0) {
                throw new IllegalArgumentException("账号已被禁用");
            }
            user.setUsername(request.getUsername().trim());
            user.setAvatarUrl(trimOrNull(request.getAvatarUrl()));
            sysUserMapper.updateById(user);
        }
        updateLastLogin(user.getId());
        String token = userSessionService.createSession(user.getId(), httpRequest);
        return AuthResponse.builder()
                .token(token)
                .user(buildProfile(user))
                .build();
    }

    public UserProfileDTO getProfile(Long userId) {
        if (userId == null) {
            return null;
        }
        SysUser user = sysUserMapper.selectById(userId);
        if (user == null) {
            return null;
        }
        return buildProfile(user);
    }

    public void logout(String token) {
        userSessionService.revoke(token);
    }

    public boolean isAdmin(Long userId) {
        if (userId == null) {
            return false;
        }
        SysUser user = sysUserMapper.selectById(userId);
        return user != null && "ADMIN".equalsIgnoreCase(user.getRole());
    }

    private void verifyCode(String email, String code, String purpose) {
        if (!StringUtils.hasText(code)) {
            throw new IllegalArgumentException("验证码不能为空");
        }
        String normalizedPurpose = normalizePurpose(purpose);
        LambdaQueryWrapper<EmailVerificationCode> query = new LambdaQueryWrapper<>();
        query.eq(EmailVerificationCode::getEmail, email)
                .eq(EmailVerificationCode::getPurpose, normalizedPurpose)
                .isNull(EmailVerificationCode::getUsedAt)
                .orderByDesc(EmailVerificationCode::getCreatedAt)
                .last("LIMIT 1");
        EmailVerificationCode record = codeMapper.selectOne(query);
        if (record == null) {
            throw new IllegalArgumentException("验证码无效或已过期");
        }
        if (record.getExpiresAt() != null && record.getExpiresAt().isBefore(LocalDateTime.now())) {
            throw new IllegalArgumentException("验证码已过期");
        }
        if (!record.getCode().equals(code.trim())) {
            throw new IllegalArgumentException("验证码错误");
        }
        record.setUsedAt(LocalDateTime.now());
        codeMapper.updateById(record);
    }

    private void updateLastLogin(Long userId) {
        if (userId == null) {
            return;
        }
        LambdaUpdateWrapper<SysUser> update = new LambdaUpdateWrapper<>();
        update.eq(SysUser::getId, userId)
                .set(SysUser::getLastLoginAt, LocalDateTime.now());
        sysUserMapper.update(null, update);
    }

    private boolean existsByEmail(String email) {
        LambdaQueryWrapper<SysUser> query = new LambdaQueryWrapper<>();
        query.eq(SysUser::getEmail, email);
        return sysUserMapper.selectCount(query) > 0;
    }

    private SysUser findByEmail(String email) {
        LambdaQueryWrapper<SysUser> query = new LambdaQueryWrapper<>();
        query.eq(SysUser::getEmail, email);
        return sysUserMapper.selectOne(query);
    }

    private UserProfileDTO buildProfile(SysUser user) {
        return UserProfileDTO.builder()
                .id(user.getId())
                .username(user.getUsername())
                .email(user.getEmail())
                .avatarUrl(user.getAvatarUrl())
                .role(user.getRole())
                .provider(user.getProvider())
                .build();
    }

    private String normalizePurpose(String purpose) {
        String value = purpose != null ? purpose.trim().toUpperCase() : "";
        if (!"REGISTER".equals(value) && !"LOGIN".equals(value)) {
            throw new IllegalArgumentException("验证码用途不正确");
        }
        return value;
    }

    private String buildDefaultUsername(String email) {
        int at = email.indexOf('@');
        String prefix = at > 0 ? email.substring(0, at) : email;
        return prefix.length() > 32 ? prefix.substring(0, 32) : prefix;
    }

    private String normalizeEmail(String email) {
        if (!StringUtils.hasText(email)) {
            return null;
        }
        return email.trim().toLowerCase(Locale.ROOT);
    }

    private String trimOrNull(String value) {
        if (!StringUtils.hasText(value)) {
            return null;
        }
        return value.trim();
    }
}
