package com.hmdp.interceptor;

import cn.hutool.core.util.StrUtil;
import com.hmdp.config.AuthProperties;
import com.hmdp.context.UserHolder;
import com.hmdp.dto.UserDTO;
import com.hmdp.utils.RedisConstants;
import com.hmdp.utils.TokenUtils;
import jakarta.annotation.Resource;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

import java.util.Map;
import java.util.concurrent.TimeUnit;

/**
 * 登录态恢复拦截器：解析 Authorization 中的 token，从 Redis 读取会话并写入 UserHolder。
 * <p>
 * 注册在所有路径上且优先级最高，但从不拦截请求——即使未登录也放行，
 * 是否必须登录由 {@link LoginInterceptor} 决定，从而支持公开接口携带登录态。
 */
@Slf4j
@Component
public class RefreshTokenInterceptor implements HandlerInterceptor {

    @Resource
    private StringRedisTemplate stringRedisTemplate;

    @Resource
    private AuthProperties authProperties;

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        String token = TokenUtils.normalize(request.getHeader("Authorization"));
        if (StrUtil.isBlank(token)) {
            return true;
        }

        String tokenKey = RedisConstants.LOGIN_USER_KEY + token;
        Map<Object, Object> session = stringRedisTemplate.opsForHash().entries(tokenKey);
        if (session.isEmpty()) {
            return true;
        }

        try {
            UserDTO user = new UserDTO();
            user.setId(Long.valueOf(String.valueOf(session.get("id"))));
            user.setNickName(StrUtil.blankToDefault((String) session.get("nickName"), ""));
            user.setIcon(StrUtil.blankToDefault((String) session.get("icon"), ""));
            UserHolder.saveUser(user);
            refreshIfNeeded(tokenKey, user.getId());
        } catch (Exception e) {
            // 会话数据损坏（如 id 非法）时直接删除，避免每次请求反复报错
            log.warn("登录态数据异常，已清理该会话");
            stringRedisTemplate.delete(tokenKey);
        }
        return true;
    }

    @Override
    public void afterCompletion(HttpServletRequest request, HttpServletResponse response,
                                Object handler, Exception ex) {
        UserHolder.removeUser();
    }

    /**
     * 滑动续期：仅当剩余 TTL 低于阈值时才重置，避免每个请求都写 Redis。
     */
    private void refreshIfNeeded(String tokenKey, Long userId) {
        Long ttl = stringRedisTemplate.getExpire(tokenKey, TimeUnit.SECONDS);
        if (ttl == null) {
            return;
        }
        if (ttl == -1 || (ttl >= 0 && ttl < authProperties.getTokenRefreshThreshold().toSeconds())) {
            stringRedisTemplate.expire(tokenKey, authProperties.getTokenTtl());
            stringRedisTemplate.expire(RedisConstants.LOGIN_USER_TOKENS_KEY + userId,
                    authProperties.getTokenTtl());
        }
    }
}
