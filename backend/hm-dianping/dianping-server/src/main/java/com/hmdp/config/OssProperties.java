package com.hmdp.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * 阿里云 OSS 配置，对应 application.yml 中的 hmdp.oss.*。
 */
@Data
@Component
@ConfigurationProperties(prefix = "hmdp.oss")
public class OssProperties {

    /** OSS 访问端点，如 https://oss-cn-beijing.aliyuncs.com */
    private String endpoint;

    /** Bucket 名称 */
    private String bucket;

    private String accessKeyId;

    private String accessKeySecret;

    /** 拼接对象公网访问 URL 的前缀 */
    public String urlPrefix() {
        String host = endpoint.replaceFirst("^https?://", "");
        if (host.endsWith("/")) {
            host = host.substring(0, host.length() - 1);
        }
        return "https://" + bucket + "." + host + "/";
    }
}
