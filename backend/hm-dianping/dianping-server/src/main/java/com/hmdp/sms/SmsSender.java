package com.hmdp.sms;

/**
 * 短信发送抽象，实现类由 hmdp.sms.provider 决定（如 mock、aliyun）。
 */
public interface SmsSender {

    /**
     * 发送登录验证码。
     */
    void sendLoginCode(String phone, String code);
}
