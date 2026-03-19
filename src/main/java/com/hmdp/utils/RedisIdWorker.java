package com.hmdp.utils;

import org.apache.ibatis.javassist.LoaderClassPath;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;

@Component
public class RedisIdWorker {
    
    
    public static final long BEGIN_TIMESTAMP=1640995222L;
    //TODO 这是构造器注入！！
    private final StringRedisTemplate stringRedisTemplate;
    
    public RedisIdWorker(StringRedisTemplate stringRedisTemplate) {
        this.stringRedisTemplate = stringRedisTemplate;
    }
    
    public Long nextId(String keyPrefix)
    {
    
        //TODO 传递过来的参数keyPrefix是什么？
        //TODO 就是区分业务的key的前缀
        
        
        
        //生成时间戳
        LocalDateTime now=LocalDateTime.now();  //获取当前时间，为了
        long timestamp = System.currentTimeMillis();
        long timeSecond=timestamp/1000;  //向下取整毫秒转换为秒   ，毫秒和秒的转换并非60进制，而是1000进制
        long timeStampMe=timeSecond-BEGIN_TIMESTAMP;
        
        
        String date=now.format(DateTimeFormatter.ofPattern("yyyy:MM:dd"));
        
        //生成序列号，且让其自增长
        long count = stringRedisTemplate.opsForValue().increment("icr" + keyPrefix + ":" + date);
        
        //拼接并且返回
        return timeStampMe<<32|count;
    }
    
    
    
    
    
}
