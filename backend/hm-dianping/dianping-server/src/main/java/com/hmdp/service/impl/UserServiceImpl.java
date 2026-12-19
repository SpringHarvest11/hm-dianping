package com.hmdp.service.impl;

import cn.hutool.core.util.RandomUtil;
import cn.hutool.core.util.StrUtil;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import com.hmdp.config.AuthProperties;
import com.hmdp.context.UserHolder;
import com.hmdp.dto.LoginFormDTO;
import com.hmdp.dto.UserDTO;
import com.hmdp.entity.User;
import com.hmdp.exception.BizException;
import com.hmdp.mapper.UserMapper;
import com.hmdp.service.IUserService;
import com.hmdp.sms.SmsSender;
import com.hmdp.utils.PasswordEncoder;
import com.hmdp.utils.RedisConstants;
import com.hmdp.utils.RegexUtils;
import com.hmdp.utils.SystemConstants;
import com.hmdp.utils.TokenUtils;
import jakarta.annotation.Resource;
import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Service;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.security.SecureRandom;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Base64;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

/**
 * <p>
 * 用户登录与验证码业务实现：验证码和会话存 Redis，用户数据存 MySQL。
 * </p>
 *
 * @author nie
 * @since 2021-12-22
 */
@Slf4j
@Service
public class UserServiceImpl extends ServiceImpl<UserMapper, User> implements IUserService {

    private static final SecureRandom SECURE_RANDOM = new SecureRandom();
    private static final Base64.Encoder TOKEN_ENCODER = Base64.getUrlEncoder().withoutPadding();

    // 固定窗口计数：只在首次写入时设置 TTL，用于验证码日限和 IP 限流。
    private static final DefaultRedisScript<Long> INCR_WITH_TTL_SCRIPT = new DefaultRedisScript<>("""
            local count = redis.call('INCR', KEYS[1])
            if count == 1 then
                redis.call('PEXPIRE', KEYS[1], ARGV[1])
            end
            return count
            """, Long.class);

    // 原子校验验证码：1 成功、0 过期、-1 错误、-2 已锁定；并发下不会重复消费。
    private static final DefaultRedisScript<Long> VERIFY_CODE_SCRIPT = new DefaultRedisScript<>("""
            if redis.call('EXISTS', KEYS[3]) == 1 then
                return -2
            end
            local code = redis.call('GET', KEYS[1])
            if not code then
                return 0
            end
            if code ~= ARGV[1] then
                local attempts = redis.call('INCR', KEYS[2])
                if attempts == 1 then
                    redis.call('PEXPIRE', KEYS[2], ARGV[3])
                end
                if attempts >= tonumber(ARGV[2]) then
                    redis.call('DEL', KEYS[1])
                    redis.call('SET', KEYS[3], '1', 'PX', ARGV[4])
                end
                return -1
            end
            redis.call('DEL', KEYS[1])
            redis.call('DEL', KEYS[2])
            return 1
            """, Long.class);

    // 会话 Hash 与用户 Token 集合同时写入并设置 TTL，避免产生永不过期的登录态。
    private static final DefaultRedisScript<Long> SAVE_TOKEN_SCRIPT = new DefaultRedisScript<>("""
            redis.call('HSET', KEYS[1], 'id', ARGV[1], 'nickName', ARGV[2], 'icon', ARGV[3])
            redis.call('PEXPIRE', KEYS[1], ARGV[4])
            redis.call('SADD', KEYS[2], ARGV[5])
            redis.call('PEXPIRE', KEYS[2], ARGV[4])
            return 1
            """, Long.class);

    @Resource
    private StringRedisTemplate stringRedisTemplate;

    @Resource
    private SmsSender smsSender;

    @Resource
    private AuthProperties authProperties;

    @Override
    public void sendCode(String phone) {
        String normalizedPhone = StrUtil.trim(phone);
        if (RegexUtils.isPhoneInvalid(normalizedPhone)) {
            throw new BizException("手机号格式不正确");
        }

        // 先抢占冷却 key，防止并发请求同时触发短信发送。
        acquireCooldown(normalizedPhone);
        // 再按手机号和 IP 做限流，控制短信成本和轰炸风险。
        checkDailyLimit(normalizedPhone);
        checkIpLimit();

        // 只存验证码；重新发送会覆盖旧验证码并清空失败次数。
        String code = generateCode();
        String codeKey = codeKey(normalizedPhone);
        stringRedisTemplate.opsForValue().set(codeKey, code, authProperties.getCodeTtl());
        stringRedisTemplate.delete(attemptKey(normalizedPhone));

        try {
            smsSender.sendLoginCode(normalizedPhone, code);
        } catch (Exception e) {
            log.error("发送登录验证码失败, phone={}", StrUtil.hide(normalizedPhone, 3, 7), e);
            throw new BizException("验证码发送失败，请稍后重试");
        }
        log.info("登录验证码已发送, phone={}", StrUtil.hide(normalizedPhone, 3, 7));
    }

    @Override
    public String login(LoginFormDTO loginForm) {
        if (loginForm == null) {
            throw new BizException("登录参数不能为空");
        }
        String phone = StrUtil.trim(loginForm.getPhone());
        if (RegexUtils.isPhoneInvalid(phone)) {
            throw new BizException("手机号格式不正确");
        }

        // 验证码登录允许自动注册；密码登录只允许已注册用户。
        User user;
        if (StrUtil.isNotBlank(loginForm.getCode())) {
            verifyCode(phone, loginForm.getCode().trim());
            user = getOrCreateUser(phone);
        } else if (StrUtil.isNotBlank(loginForm.getPassword())) {
            user = loginByPassword(phone, loginForm.getPassword());
        } else {
            throw new BizException("请输入验证码或密码");
        }
        return createToken(user);
    }

    @Override
    public UserDTO queryUserById(Long userId) {
        User user = getById(userId);
        if (user == null) {
            throw new BizException("用户不存在");
        }
        UserDTO dto = new UserDTO();
        dto.setId(user.getId());
        dto.setNickName(user.getNickName());
        dto.setIcon(user.getIcon());
        return dto;
    }

    @Override
    public void logout(String authorization) {
        String token = TokenUtils.normalize(authorization);
        if (StrUtil.isBlank(token)) {
            return;
        }
        // 重复登出保持幂等：Token 已失效时直接返回。
        String tokenKey = RedisConstants.LOGIN_USER_KEY + token;
        Object userId = stringRedisTemplate.opsForHash().get(tokenKey, "id");
        if (userId != null) {
            stringRedisTemplate.opsForSet()
                    .remove(RedisConstants.LOGIN_USER_TOKENS_KEY + userId, token);
        }
        stringRedisTemplate.delete(tokenKey);
        UserHolder.removeUser();
    }

    private void acquireCooldown(String phone) {
        Duration cooldown = authProperties.getCodeCooldown();
        if (cooldown.isZero() || cooldown.isNegative()) {
            return;
        }
        // SET NX EX：同一手机号在冷却期内只能有一个请求发送成功。
        Boolean acquired = stringRedisTemplate.opsForValue()
                .setIfAbsent(RedisConstants.LOGIN_CODE_COOLDOWN_KEY + phone, "1", cooldown);
        if (!Boolean.TRUE.equals(acquired)) {
            throw new BizException("验证码发送过于频繁，请稍后再试");
        }
    }

    private void checkDailyLimit(String phone) {
        int limit = authProperties.getCodeDailyLimit();
        if (limit <= 0) {
            return;
        }
        // 日限按自然日过期，避免固定 24 小时窗口跨天不重置。
        long secondsUntilTomorrow = Duration.between(
                LocalDateTime.now(), LocalDate.now().plusDays(1).atStartOfDay()).getSeconds();
        checkLimit(RedisConstants.LOGIN_CODE_DAILY_KEY + phone, limit,
                Duration.ofSeconds(Math.max(secondsUntilTomorrow, 1)), "今日验证码发送次数已达上限");
    }

    private void checkIpLimit() {
        int limit = authProperties.getCodeIpLimit();
        if (limit <= 0) {
            return;
        }
        checkLimit(RedisConstants.LOGIN_CODE_IP_KEY + resolveClientIp(), limit,
                Duration.ofHours(1), "操作过于频繁，请稍后再试");
    }

    private void checkLimit(String key, int limit, Duration ttl, String message) {
        if (increment(key, ttl) > limit) {
            throw new BizException(message);
        }
    }

    private long increment(String key, Duration ttl) {
        Long count = stringRedisTemplate.execute(INCR_WITH_TTL_SCRIPT,
                Collections.singletonList(key), String.valueOf(ttl.toMillis()));
        return count == null ? 0 : count;
    }

    private void verifyCode(String phone, String code) {
        if (RegexUtils.isSmsCodeInvalid(code)) {
            throw new BizException("验证码格式不正确");
        }
        Long result = stringRedisTemplate.execute(VERIFY_CODE_SCRIPT,
                java.util.List.of(codeKey(phone), attemptKey(phone), lockKey(phone)),
                code,
                String.valueOf(authProperties.getCodeMaxAttempts()),
                String.valueOf(authProperties.getCodeTtl().toMillis()),
                String.valueOf(authProperties.getCodeLockTtl().toMillis()));
        if (result == null) {
            throw new BizException("验证码校验失败，请稍后重试");
        }
        // Lua 返回值含义：1 成功、0 过期、-1 验证码错误、-2 已锁定。
        if (result == 1L) {
            return;
        }
        if (result == -2L) {
            throw new BizException("验证码错误次数过多，请稍后再试");
        }
        if (result == -1L) {
            throw new BizException("验证码错误或已过期");
        }
        throw new BizException("验证码已过期，请重新获取");
    }

    private User loginByPassword(String phone, String password) {
        // 密码失败锁定与验证码锁定使用不同 key，互不影响。
        String lockKey = RedisConstants.LOGIN_PASSWORD_LOCK_KEY + phone;
        if (Boolean.TRUE.equals(stringRedisTemplate.hasKey(lockKey))) {
            throw new BizException("密码错误次数过多，请稍后再试");
        }

        User user = lambdaQuery().eq(User::getPhone, phone).one();
        if (user == null || StrUtil.isBlank(user.getPassword())) {
            recordPasswordFailure(phone);
            throw new BizException("手机号或密码错误");
        }
        boolean matches;
        try {
            matches = PasswordEncoder.matches(user.getPassword(), password);
        } catch (RuntimeException e) {
            log.warn("用户密码数据格式异常, userId={}", user.getId());
            matches = false;
        }
        if (!matches) {
            recordPasswordFailure(phone);
            throw new BizException("手机号或密码错误");
        }
        stringRedisTemplate.delete(RedisConstants.LOGIN_PASSWORD_FAIL_KEY + phone);
        return user;
    }

    private void recordPasswordFailure(String phone) {
        int maxAttempts = authProperties.getPasswordMaxAttempts();
        Duration lockTtl = authProperties.getPasswordLockTtl();
        if (maxAttempts <= 0 || lockTtl.isZero() || lockTtl.isNegative()) {
            return;
        }
        // 达到阈值后设置锁 key，并清空失败计数，锁定期间不再校验密码。
        String failKey = RedisConstants.LOGIN_PASSWORD_FAIL_KEY + phone;
        if (increment(failKey, lockTtl) >= maxAttempts) {
            stringRedisTemplate.opsForValue()
                    .set(RedisConstants.LOGIN_PASSWORD_LOCK_KEY + phone, "1", lockTtl);
            stringRedisTemplate.delete(failKey);
        }
    }

    private User getOrCreateUser(String phone) {
        User user = lambdaQuery().eq(User::getPhone, phone).one();
        if (user != null) {
            return user;
        }

        // 唯一索引是并发注册的最终防线：插入冲突说明其他请求已创建，回查即可。
        User newUser = new User()
                .setPhone(phone)
                .setNickName(SystemConstants.USER_NICK_NAME_PREFIX + RandomUtil.randomString(10))
                .setIcon("");
        try {
            if (!save(newUser)) {
                throw new BizException("登录失败，请稍后重试");
            }
            log.info("新用户自动注册成功, userId={}, phone={}",
                    newUser.getId(), StrUtil.hide(phone, 3, 7));
            return newUser;
        } catch (DuplicateKeyException e) {
            user = lambdaQuery().eq(User::getPhone, phone).one();
            if (user == null) {
                throw new BizException("登录失败，请稍后重试");
            }
            return user;
        }
    }

    private String createToken(User user) {
        // Token 只返回给前端，Redis 中仅保存 id、昵称和头像，不保存密码等敏感信息。
        String token = generateToken();
        Map<String, String> session = new HashMap<>(3);
        session.put("id", String.valueOf(user.getId()));
        session.put("nickName", StrUtil.blankToDefault(user.getNickName(), ""));
        session.put("icon", StrUtil.blankToDefault(user.getIcon(), ""));

        stringRedisTemplate.execute(SAVE_TOKEN_SCRIPT,
                java.util.List.of(RedisConstants.LOGIN_USER_KEY + token,
                        RedisConstants.LOGIN_USER_TOKENS_KEY + user.getId()),
                session.get("id"), session.get("nickName"), session.get("icon"),
                String.valueOf(authProperties.getTokenTtl().toMillis()), token);
        return token;
    }

    //生成 Redis 验证码存储 key 格式为 login:code:login:phone
    private String codeKey(String phone) {
        return RedisConstants.LOGIN_CODE_KEY + RedisConstants.LOGIN_CODE_SCENE_LOGIN + ":" + phone;
    }

    private String attemptKey(String phone) {
        return RedisConstants.LOGIN_CODE_ATTEMPT_KEY + RedisConstants.LOGIN_CODE_SCENE_LOGIN + ":" + phone;
    }

    private String lockKey(String phone) {
        return RedisConstants.LOGIN_CODE_LOCK_KEY + RedisConstants.LOGIN_CODE_SCENE_LOGIN + ":" + phone;
    }

    //生成 000000到 999999 之间的随机六位验证码
    private String generateCode() {
        // 使用 SecureRandom，避免验证码可被预测。
        return String.format("%06d", SECURE_RANDOM.nextInt(1_000_000));
    }

    private String generateToken() {
        byte[] bytes = new byte[32];
        SECURE_RANDOM.nextBytes(bytes);
        return TOKEN_ENCODER.encodeToString(bytes);
    }

    //从当前请求中解析出客户端IP
    private String resolveClientIp() {
        //从Spring 的线程上下文里拿到当前请求
        ServletRequestAttributes attributes =
                (ServletRequestAttributes) RequestContextHolder.getRequestAttributes();
        if (attributes == null) {
            return "unknown";
        }
        HttpServletRequest request = attributes.getRequest();
        //获取直接连接方IP
        String remoteAddr = request.getRemoteAddr();
        //判断是否为本机回环地址
        // 只有本机 nginx 转发时才信任 X-Forwarded-For，避免客户端伪造 IP 绕过限流。
        if (isLoopback(remoteAddr)) {
            String forwarded = request.getHeader("X-Forwarded-For");
            if (StrUtil.isNotBlank(forwarded)) {
                //X-Forwarded-For： 客户端IP，代理1IP，代理2IP
                return forwarded.split(",")[0].trim();
            }
        }
        return remoteAddr;
    }

    //如果没有经过代理，就是客户端IP；如果经过 Nginx，通常得到的是 Nginx 所在机器的IP
    private boolean isLoopback(String ip) {
        return "127.0.0.1".equals(ip) || "0:0:0:0:0:0:0:1".equals(ip) || "::1".equals(ip);
    }
}
