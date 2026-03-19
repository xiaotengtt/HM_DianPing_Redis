package com.hmdp.service.impl;

import cn.hutool.core.bean.copier.CopyOptions;
import cn.hutool.core.util.RandomUtil;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.hmdp.dto.LoginFormDTO;
import com.hmdp.dto.Result;
import com.hmdp.dto.UserDTO;
import com.hmdp.entity.User;
import com.hmdp.mapper.UserMapper;
import com.hmdp.service.IUserService;
import com.hmdp.utils.RedisConstants;
import com.hmdp.utils.RegexUtils;
import lombok.extern.slf4j.Slf4j;
import cn.hutool.core.bean.BeanUtil;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import javax.servlet.http.HttpSession;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import static com.hmdp.utils.SystemConstants.USER_NICK_NAME_PREFIX;

/**
 * <p>
 * 服务实现类
 * </p>
 *
 * @author 虎哥
 * @since 2021-12-22
 */
@Service
@Slf4j
public class UserServiceImpl extends ServiceImpl<UserMapper, User> implements IUserService {

    /**
     * 基于Redis实现Session共享
     */
    @Autowired
    private StringRedisTemplate stringRedisTemplate;

    /**
     * 向用户发送手机验证码
     */
    @Override
    public Result sendCode(String phone, HttpSession session) {
        //第一步先校验手机号，已经提供在utils包下的一个工具类了
        if(RegexUtils.isPhoneInvalid(phone))
        {
            //如果不符合则返回错误信息
            return Result.fail("手机号格式错误");
        }
        //如果符合，则生成验证码
        String code = RandomUtil.randomNumbers(6);
        
        
        //修改部分：从保存用户到session=>保存到Redis     原代码：session.setAttribute("user", BeanUtil.copyProperties(user, UserDTO.class));
        //为了区分和其他业务，万一其他业务也加入手机号，可能会冲突，所以此处存储的Key需要加前缀
        stringRedisTemplate.opsForValue().set(RedisConstants.LOGIN_CODE_KEY +phone,code,RedisConstants.LOGIN_CODE_TTL, TimeUnit.MINUTES);
        
        
        //发送验证码到用户  --这个没法做，所以就假装做一下
        log.debug("发送短信验证码成功，验证码：{}",code);
        
        
        //返回OK
        return Result.ok();
    }
    /**
     * 用户登录功能的实现
     */
    @Override
    public Result login(LoginFormDTO loginForm, HttpSession session) {
        //实现登录功能  --已完成
        //首先还是校验手机号（任何时候都要校验，因为你永远不知道用户会做什么）
        String phone=loginForm.getPhone();
        if(RegexUtils.isPhoneInvalid(phone))
        {
            return Result.fail("手机号格式错误");
        }
        //手机号校验通过，校验验证码,此处修改，从Session中取出变为从Redis中取出
        //存入的Key和取出的key要保持一致，你自己要记得
        Object cacheCode=stringRedisTemplate.opsForValue().get(RedisConstants.LOGIN_CODE_KEY+phone);
        //Object cacheCode=session.getAttribute("code");
        String code =loginForm.getCode();
        if(cacheCode==null || !cacheCode.toString().equals(code))
        {
            //不一致，则报错
            return Result.fail("验证码不一致");
        }

        //一致，根据手机号查询用户（涉及SQL）
        //涉及mybatisplus
        User user = query().eq("phone", phone).one();
        //判断用户是否存在
        if(user==null)
        {
            //如果用户不存在，则需要注册新用户
            user = createUserWithPhone(phone);
        }
        //修改内容：保存用户到=>Redis=>生成Token，作为登录令牌=>将生成的User对象转为Hash存储=>返回Token给前端
        String token= UUID.randomUUID().toString();
   
        //这一步是将User对象转为Hash存储
        UserDTO userDTO= BeanUtil.copyProperties(user,UserDTO.class);
        Map<String, Object> userMap = BeanUtil.beanToMap(
                userDTO,
                new HashMap<>(),
                CopyOptions.create()
                        .setIgnoreNullValue(true) // 忽略 null
                        .setFieldValueEditor((fieldName, fieldValue) ->
                                fieldValue == null ? null : fieldValue.toString() // 全部转 String
                        )
        );
        //存储
        String tokenKey=RedisConstants.LOGIN_USER_KEY+token;
        stringRedisTemplate.opsForHash().putAll(tokenKey,userMap);
        
        
        //解决缓存已满的问题：给存入的Token设置有效期
        stringRedisTemplate.expire(tokenKey,RedisConstants.LOGIN_USER_TTL,TimeUnit.MINUTES);
        //我们修改的是这一部分，从保存用户到session=>保存到Redis
        //session.setAttribute("user", BeanUtil.copyProperties(user, UserDTO.class));
        //还有一个问题：我们的有效期规则应该是“只要用户不断地访问我，我就应该刷新有效期，让其一直为30分钟
        //如何实现刷新？=>借助拦截校验

        return Result.ok(token);
    }
    
    private User createUserWithPhone(String phone){
        //创建用户
        User user =new User();
        user.setPhone(phone);
        //随机生成用户昵称
        user.setNickName(USER_NICK_NAME_PREFIX+RandomUtil.randomNumbers(10));
        //保存用户
        save(user);
        return user;
    }
}
