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

    /** 商铺分页缓存版本号，商铺写操作递增该值使旧分页缓存整体失效 */
    public static final String CACHE_SHOP_LIST_VERSION_KEY = "cache:shop:list:version";
    /** 按分类分页缓存：cache:shop:type:{version}:{typeId}:{current} */
    public static final String CACHE_SHOP_TYPE_PAGE_KEY = "cache:shop:type:";
    /** 按名称搜索分页缓存：cache:shop:name:{version}:{keywordMd5}:{current} */
    public static final String CACHE_SHOP_NAME_PAGE_KEY = "cache:shop:name:";
    /** 商铺分类列表缓存 */
    public static final String CACHE_SHOP_TYPE_LIST_KEY = "cache:shop-type:list";
    /** 缓存重建互斥锁：lock:cache:{cacheKey} */
    public static final String LOCK_CACHE_KEY = "lock:cache:";
    public static final Long LOCK_CACHE_TTL = 5L;

    public static final String LOCK_SHOP_KEY = "lock:shop:";
    public static final Long LOCK_SHOP_TTL = 10L;

    public static final String SECKILL_STOCK_KEY = "seckill:stock:";
    public static final String BLOG_LIKED_KEY = "blog:liked:";
    /** 用户关注集合：follow:{userId}，成员为被关注用户 id */
    public static final String FOLLOW_KEY = "follow:";
    public static final String FEED_KEY = "feed:";
    /** 商铺 GEO 索引：shop:geo:{typeId}，member 为商铺 id */
    public static final String SHOP_GEO_KEY = "shop:geo:";
    public static final String USER_SIGN_KEY = "sign:";
}
