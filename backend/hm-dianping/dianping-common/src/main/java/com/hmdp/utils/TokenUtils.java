package com.hmdp.utils;

import cn.hutool.core.util.StrUtil;

/**
 * Authorization 请求头解析工具。
 */
public final class TokenUtils {

    private static final String BEARER_PREFIX = "Bearer ";

    private TokenUtils() {
    }

    /**
     * 从 Authorization 头中提取 token，兼容裸 token 和 "Bearer {token}" 两种写法。
     *
     * @return 去除空白后的 token，未提供时返回 null
     */
    public static String normalize(String authorization) {
        if (StrUtil.isBlank(authorization)) {
            return null;
        }
        String token = authorization.trim();
        if (StrUtil.startWithIgnoreCase(token, BEARER_PREFIX)) {
            token = token.substring(BEARER_PREFIX.length()).trim();
        }
        return StrUtil.emptyToNull(token);
    }
}
