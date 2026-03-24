package com.monquiet.autogpt.service;

import com.monquiet.autogpt.config.AuthMailProperties;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.mail.MailProperties;
import org.springframework.mail.MailException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

@Slf4j
@Service
public class AuthMailService {

    @Autowired(required = false)
    private JavaMailSender mailSender;

    @Autowired(required = false)
    private MailProperties mailProperties;

    @Autowired
    private AuthMailProperties authMailProperties;

    public boolean isConfigured() {
        return mailSender != null && StringUtils.hasText(resolveFromAddress());
    }

    public void sendVerificationCode(String email, String code, String purpose) {
        if (!isConfigured()) {
            throw new IllegalStateException("邮件服务未配置，无法发送验证码");
        }

        SimpleMailMessage message = new SimpleMailMessage();
        message.setFrom(resolveFromAddress());
        message.setTo(email);
        message.setSubject(buildSubject(purpose));
        message.setText(buildBody(code, purpose));

        try {
            mailSender.send(message);
        } catch (MailException ex) {
            log.warn("验证码邮件发送失败, email={}", email, ex);
            throw new IllegalStateException("验证码邮件发送失败，请检查 SMTP 配置");
        }
    }

    private String buildSubject(String purpose) {
        String prefix = trimToNull(authMailProperties.getSubjectPrefix());
        String suffix = "REGISTER".equalsIgnoreCase(purpose) ? "注册验证码" : "登录验证码";
        return prefix != null ? prefix + " " + suffix : suffix;
    }

    private String buildBody(String code, String purpose) {
        String scene = "REGISTER".equalsIgnoreCase(purpose) ? "注册" : "登录";
        return "您好，\n\n"
                + "您本次用于 " + scene + " 的验证码是：" + code + "\n"
                + "验证码 10 分钟内有效，请勿泄露给他人。\n"
                + "如果这不是您的操作，请忽略本邮件。\n";
    }

    private String resolveFromAddress() {
        String customFrom = trimToNull(authMailProperties.getFrom());
        if (customFrom != null) {
            return customFrom;
        }
        if (mailProperties == null) {
            return null;
        }
        return trimToNull(mailProperties.getUsername());
    }

    private String trimToNull(String value) {
        if (!StringUtils.hasText(value)) {
            return null;
        }
        return value.trim();
    }
}
