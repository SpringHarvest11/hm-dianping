package com.hmdp.service;

import com.baomidou.mybatisplus.spring.service.IService;
import com.hmdp.dto.LoginFormDTO;
import com.hmdp.dto.UserDTO;
import com.hmdp.entity.User;

/**
 * <p>
 *  服务类
 * </p>
 *
 * @author nie
 * @since 2021-12-22
 */
public interface IUserService extends IService<User> {

    /**
     * 发送登录验证码，内部包含冷却、每日次数和 IP 限流。
     */
    void sendCode(String phone);

    /**
     * 验证码或密码登录，验证码登录时新手机号自动注册。
     *
     * @return 登录 token
     */
    String login(LoginFormDTO loginForm);

    /**
     * 注销当前 token 对应的会话，幂等。
     */
    void logout(String authorization);

    /**
     * 查询用户主页展示的基本信息：id、昵称、头像。
     */
    UserDTO queryUserById(Long userId);
}
