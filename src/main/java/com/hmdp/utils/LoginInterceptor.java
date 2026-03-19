package com.hmdp.utils;

import org.springframework.web.servlet.HandlerInterceptor;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
/**
 * 登录校验功能的拦截器
 */
public class LoginInterceptor implements HandlerInterceptor {
    /**
     * 以下为登录拦截校验功能的方法
     */
    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        //它唯一要做的就是判断是否需要拦截
        if (UserHolder.getUser() == null) {
            response.setStatus(401);
            return false;
        }
        return true;  //该Return True 是给谁看的？  返回给 SpringMVC 的拦截器链（DispatcherServlet）看的
    }
}
    
//         之前的方法
//        1，获取session
//        HttpSession session=request.getSession();  //这是获取会话？这个会话对象HttpSession是什么
//        //2，获取session中的用户
//        Object user=session.getAttribute("user");
//        //3,判断用户是否存在
//        if(user==null)
//        {
//            //4,不存在，拦截，返回401状态码
//            response.setStatus(401);
//            return false;
//        }
//        //如果存在，保存用户信息到ThreadLocal   ThreadLocal还能主动去保存信息？他到底是个什么存在
//        //此处可以自己去编写ThreadLocal，也可以去自己去写一个工具类调用接口
//        UserHolder.saveUser((UserDTO) user);
//        //6,放行
//        return true;
//        //return HandlerInterceptor.super.preHandle(request, response, handler);  原本这个返回什么意思
