package com.hmdp.interceptor;

import com.hmdp.context.UserHolder;
import com.hmdp.exception.NotLoginException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

/**
 * 登录校验拦截器：UserHolder 为空则抛出 {@link NotLoginException}（HTTP 401）。
 * <p>
 * 必须在 {@link RefreshTokenInterceptor} 之后执行，此时登录态已恢复完毕。
 */
@Component
public class LoginInterceptor implements HandlerInterceptor {

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        // 放行 CORS 预检请求，浏览器不会携带 Authorization
        if ("OPTIONS".equalsIgnoreCase(request.getMethod())) {
            return true;
        }
        if (UserHolder.getUser() == null) {
            throw new NotLoginException();
        }
        return true;
    }
}
