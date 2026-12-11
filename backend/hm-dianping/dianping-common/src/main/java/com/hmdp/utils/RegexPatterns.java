package com.hmdp.utils;

/**
 * @author 虎哥
 */
public abstract class RegexPatterns {
    /**
     * 手机号正则（大陆 11 位号码，覆盖 13x-19x 常见号段）
     */
    public static final String PHONE_REGEX = "^1(?:3\\d|4[014-9]|5[0-35-9]|6[2567]|7[0-8]|8\\d|9\\d)\\d{8}$";
    /**
     * 邮箱正则
     */
    public static final String EMAIL_REGEX = "^[a-zA-Z0-9_-]+@[a-zA-Z0-9_-]+(\\.[a-zA-Z0-9_-]+)+$";
    /**
     * 密码正则。4~32位的字母、数字、下划线
     */
    public static final String PASSWORD_REGEX = "^\\w{4,32}$";
    /**
     * 验证码正则, 6位数字或字母
     */
    public static final String VERIFY_CODE_REGEX = "^[a-zA-Z\\d]{6}$";
    /**
     * 短信验证码正则, 6位数字
     */
    public static final String SMS_CODE_REGEX = "^\\d{6}$";

}
