package com.hmdp.utils;

import cn.hutool.core.bean.BeanUtil;
import cn.hutool.core.util.StrUtil;
import com.hmdp.dto.UserDTO;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.web.servlet.HandlerInterceptor;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/**
 * 刷新专用拦截器-无需拦截，只对操作刷新
 */
public class RefreshTokenInterceptor implements HandlerInterceptor {
    
    //此处这个声明和类的实例化-希望你能理解
    private StringRedisTemplate stringRedisTemplate;
    public RefreshTokenInterceptor(StringRedisTemplate stringRedisTemplate)
    {
        this.stringRedisTemplate=stringRedisTemplate;
    }
    
    /**
     * 以下为刷新token的方法
     */
    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        
        //T取请求头中的token-为什么要获取？因为要判断是否已经存在于Redis
        String token=request.getHeader("authorization");
        //T用token获取Redis中的用户
        if(StrUtil.isBlank(token))
        {
            //如果用户为空,也不拦截，直接放行
            return true;
        }
        // 基于token获取redis中的用户
        String key=RedisConstants.LOGIN_USER_KEY+token;
        Map<Object, Object> userMap = stringRedisTemplate.opsForHash().entries(key);
        //判断用户是否存在
        if(userMap.isEmpty())
        {
            //同样也放行
            return true;
        }
        //将查询到的Hash转换为UserDTO对象
        UserDTO userDTO= BeanUtil.fillBeanWithMap(userMap,new UserDTO(),false);
        //保存用户信息到ThreadLocal
        UserHolder.saveUser(userDTO);
        //刷新token=>
        stringRedisTemplate.expire(key,RedisConstants.LOGIN_USER_TTL, TimeUnit.MINUTES);
        return true;  //该Return True 是给谁看的？  返回给 SpringMVC 的拦截器链（DispatcherServlet）看的
    }
    
    /**
     * 校验之后移除用户
     */
    @Override
    public void afterCompletion(HttpServletRequest request, HttpServletResponse response, Object handler, Exception ex){
        //校验之后，要移除用户
        UserHolder.removeUser();
    }
}
