package com.hmdp.utils;

import cn.hutool.core.lang.UUID;
import org.springframework.core.io.ClassPathResource;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import java.util.Collections;
import java.util.concurrent.TimeUnit;

//TODO 此处为什么不能将以下类注册为Bean
public class SimpleRedisLock implements ILock {
    
    
    private static final String KEY_PREFIX="lock:";   //钥匙设计个前缀
    private static final String ID_PREFIX= UUID.randomUUID().toString(true)+"-";   //钥匙设计个前缀
    private static final DefaultRedisScript<Long> UNLOCK_SCRIPT;    //ctrl + shift + u   字母大写快捷键
    static {
        UNLOCK_SCRIPT = new DefaultRedisScript<>();
        UNLOCK_SCRIPT.setLocation(new ClassPathResource("unLock.lua"));
        UNLOCK_SCRIPT.setResultType(Long.class);
    }
    
    
    
    
    private StringRedisTemplate stringRedisTemplate;
    private String name;   //TODO 锁的名称不能写死
    
    
    //name应该是用户ID，以达到按照用户ID区分锁对象的目的
    public SimpleRedisLock(String name,StringRedisTemplate stringRedisTemplate)
    {
        this.name=name;
        this.stringRedisTemplate=stringRedisTemplate;
    }
    
    
    @Override
    public boolean tryLock(long timeoutSec) {
        //获取线程标识
        String threadId=ID_PREFIX+Thread.currentThread().getId();
        //获取锁  TODO 说是获得锁，其实采取的是设置的方式，写入锁成功了就算是获得了锁
        Boolean success =stringRedisTemplate.opsForValue()
                .setIfAbsent(KEY_PREFIX+name,threadId+"",timeoutSec, TimeUnit.SECONDS);
        return Boolean.TRUE.equals(success);   //TODO 这句很细节
    }
    
    
    @Override
    public void unlock()
    {
        //基于Lua脚本释放锁
        stringRedisTemplate.execute(
                UNLOCK_SCRIPT,
                Collections.singletonList(KEY_PREFIX+name),
                ID_PREFIX+Thread.currentThread().getId()
        );
    }
    
    
    
//    @Override
//    public void unlock() {
//        //为了确保释放的锁是自己的，这里要加一个判断,判断的依据就是，存取一致
//        String threadId = ID_PREFIX + Thread.currentThread().getId();
//        String id =stringRedisTemplate.opsForValue().get(KEY_PREFIX+name);
//        if(threadId.equals(id))
//        {
//            stringRedisTemplate.delete(KEY_PREFIX+name);
//        }
//    }
}
