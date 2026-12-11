package com.hmdp.utils;

public class RedisConstants {
    /** 登录验证码：login:code:{scene}:{phone} */
    public static final String LOGIN_CODE_KEY = "login:code:";
    public static final String LOGIN_CODE_SCENE_LOGIN = "login";
    public static final String LOGIN_CODE_COOLDOWN_KEY = "login:code:cd:";
    public static final String LOGIN_CODE_ATTEMPT_KEY = "login:code:attempt:";
    public static final String LOGIN_CODE_LOCK_KEY = "login:code:lock:";
    public static final String LOGIN_CODE_DAILY_KEY = "login:code:daily:";
    public static final String LOGIN_CODE_IP_KEY = "login:code:ip:";
    /** 密码错误计数 */
    public static final String LOGIN_PASSWORD_FAIL_KEY = "login:password:fail:";
    /** 密码错误锁定标记 */
    public static final String LOGIN_PASSWORD_LOCK_KEY = "login:password:lock:";
    public static final Long LOGIN_CODE_TTL = 2L;
    /** 会话 hash：login:token:{token} */
    public static final String LOGIN_USER_KEY = "login:token:";
    /** 用户全部有效 token 集合，用于注销/踢下线时批量失效 */
    public static final String LOGIN_USER_TOKENS_KEY = "login:user:tokens:";
    public static final Long LOGIN_USER_TTL = 36000L;

    public static final Long CACHE_NULL_TTL = 2L;

    public static final Long CACHE_SHOP_TTL = 30L;
    public static final String CACHE_SHOP_KEY = "cache:shop:";

    public static final String LOCK_SHOP_KEY = "lock:shop:";
    public static final Long LOCK_SHOP_TTL = 10L;

    public static final String SECKILL_STOCK_KEY = "seckill:stock:";
    public static final String BLOG_LIKED_KEY = "blog:liked:";
    public static final String FEED_KEY = "feed:";
    public static final String SHOP_GEO_KEY = "shop:geo:";
    public static final String USER_SIGN_KEY = "sign:";
}
