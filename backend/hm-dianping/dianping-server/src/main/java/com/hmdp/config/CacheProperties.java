package com.hmdp.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.time.Duration;

/**
 * 缓存相关配置，对应 application.yml 中的 hmdp.cache.*。
 */
@Data
@Component
@ConfigurationProperties(prefix = "hmdp.cache")
public class CacheProperties {

    /** 商铺分页查询缓存有效期 */
    private Duration shopPageTtl = Duration.ofMinutes(10);

    /** 空结果（无数据页/无搜索结果）的短缓存有效期，防止缓存穿透 */
    private Duration emptyTtl = Duration.ofMinutes(1);

    /** 商铺分类列表缓存有效期 */
    private Duration typeListTtl = Duration.ofHours(1);
}
