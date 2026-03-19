package com.hmdp.utils;

import cn.hutool.core.util.StrUtil;
import cn.hutool.json.JSONUtil;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;
import java.time.LocalDateTime;
import java.util.concurrent.TimeUnit;
import java.util.function.Function;
import static com.hmdp.utils.RedisConstants.*;



@Component
@Slf4j
public class CacheClient {

    //TODO 这个地方为什么不注入？   原来是提供了带参构造方法
    private StringRedisTemplate stringRedisTemplate;
    
    //构造方法
    public CacheClient(StringRedisTemplate stringRedisTemplate)
    {
        this.stringRedisTemplate=stringRedisTemplate;
    }
    
    
    //以下定义向Redis写入内容的方法,分为两种写入一种是不带逻辑过期的写入，另一种是带逻辑过期的写入
    public void set(String key, Object value, Long time , TimeUnit unit)
    {
        stringRedisTemplate.opsForValue().set(key, JSONUtil.toJsonStr(value),time,unit);
    }
    public void setWithLogicalExpireTime(String key, Object value, Long time , TimeUnit unit)
    {
        RedisData redisData=new RedisData();
        redisData.setData(value);
        redisData.setExpireTime(LocalDateTime.now().plusSeconds(unit.toSeconds(time)));
        //此处为何？TODO
        stringRedisTemplate.opsForValue().set(key, JSONUtil.toJsonStr(redisData));
    }
    
    /**
     * 缓存穿透方法
     */
    public <R,ID> R queryWithPassThrough(String keyPrefix, ID id, Class<R> type, Function<ID,R> dbFallBack) {    //TODO 返回值泛型的定义
        String key = keyPrefix+ id;
        //1,先去Redis中查询商户是否存在
        String JSON = stringRedisTemplate.opsForValue().get(key);
        if(StrUtil.isNotBlank((JSON)))   //该isNotBlank是不是还有判断字符串是空串的功能？   yes
        {
            //如果商户不为空，可以直接返回
            return JSONUtil.toBean(JSON,type);  //TODO 此处为什么没有了.calss
        }
        //因为之前把空值也加入了数据库，此时需要去判断命中的是否是空值  确实会命中，但是不显示返回信息
        if(JSON!=null)
        {
            return null;
        }
        //2，如不存在，则去数据库中查询商户是否存在
        //R r = getById(id);   //TODO 此处不可能帮你查，因为类型都不确定 ，所以此处不能写，要作为逻辑传递过来 =>函数式编程
        R r=dbFallBack.apply(id);
        
        if(r == null)
        {
            //数据库不存在该店铺ID，则返回错误，而且为了防止缓存穿透=>修改，数据库不存在也将该查询存入Redis，并且设置一个较短的TTL
            stringRedisTemplate.opsForValue().set(key," ",CACHE_NULL_TTL, TimeUnit.MINUTES);
            return null;
        }
        //将查询到的上午存入Redis=>为了实现超时剔除，此代码需要修改，加上超时时间
        stringRedisTemplate.opsForValue().set(key,JSONUtil.toJsonStr(r),CACHE_SHOP_TTL, TimeUnit.MINUTES);
        //返回商户
        return r;
    }
    
    
    
    
}
