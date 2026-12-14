package com.hmdp.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.time.Duration;

/**
 * 认证相关配置，对应 application.yml 中的 hmdp.auth.*。
 * <p>
 * 限流阈值设为 0 或负数时表示关闭该项限制（见 UserServiceImpl）。
 */
@Data
@Component
@ConfigurationProperties(prefix = "hmdp.auth")
public class AuthProperties {

    /** 验证码有效期 */
    private Duration codeTtl = Duration.ofMinutes(5);

    /** 同一手机号发送验证码的最小间隔 */
    private Duration codeCooldown = Duration.ofSeconds(60);

    /** 验证码错误次数超限后的锁定时间 */
    private Duration codeLockTtl = Duration.ofMinutes(15);

    /** 单个验证码允许的最大错误次数 */
    private int codeMaxAttempts = 5;

    /** 单个手机号每日发送上限 */
    private int codeDailyLimit = 10;

    /** 单个 IP 每小时发送上限 */
    private int codeIpLimit = 20;


    /** 密码连续错误多少次后锁定 */
    private int passwordMaxAttempts = 5;

    /** 密码错误锁定时长 */
    private Duration passwordLockTtl = Duration.ofMinutes(15);


    /** 登录 token 有效期（滑动续期） */
    private Duration tokenTtl = Duration.ofHours(10);

    /** 剩余有效期低于该值时触发续期 */
    private Duration tokenRefreshThreshold = Duration.ofMinutes(30);
}
