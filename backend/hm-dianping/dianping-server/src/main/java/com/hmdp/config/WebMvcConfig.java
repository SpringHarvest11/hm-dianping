package com.hmdp.config;

import com.hmdp.interceptor.LoginInterceptor;
import com.hmdp.interceptor.RefreshTokenInterceptor;
import jakarta.annotation.Resource;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * MVC 拦截器注册：order 0 恢复登录态，order 1 校验登录态。
 */
@Configuration
public class WebMvcConfig implements WebMvcConfigurer {

    @Resource
    private RefreshTokenInterceptor refreshTokenInterceptor;

    @Resource
    private LoginInterceptor loginInterceptor;

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        // 先恢复登录态，所有路径都放行
        registry.addInterceptor(refreshTokenInterceptor)
                .addPathPatterns("/**")
                .order(0);

        // 再校验登录态，只排除公开接口；
        // "/blog/*" 仅匹配单段路径，/blog/of/me、/blog/of/follow 仍需登录
        registry.addInterceptor(loginInterceptor)
                .addPathPatterns("/**")
                .excludePathPatterns(
                        "/user/code",
                        "/user/login",
                        "/user/info/**",
                        "/shop/**",
                        "/shop-type/**",
                        "/voucher/list/**",
                        "/blog/hot",
                        "/blog/*",
                        "/blog/of/user",
                        "/blog/likes/**",
                        "/error"
                )
                .order(1);
    }
}
