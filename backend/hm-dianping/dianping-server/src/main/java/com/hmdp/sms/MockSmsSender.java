package com.hmdp.sms;

import cn.hutool.core.util.StrUtil;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * 本地/测试环境短信实现：只打日志，不真正发送。
 * <p>
 * 必须在配置中显式设置 hmdp.sms.provider=mock 才会生效，
 * 未配置时没有可用实现，应用启动即失败，避免生产误用。
 */
@Slf4j
@Component
@ConditionalOnProperty(prefix = "hmdp.sms", name = "provider", havingValue = "mock")
public class MockSmsSender implements SmsSender {

    @Override
    public void sendLoginCode(String phone, String code) {
        log.info("开发环境短信验证码 phone={}, code={}", StrUtil.hide(phone, 3, 7), code);
    }
}
