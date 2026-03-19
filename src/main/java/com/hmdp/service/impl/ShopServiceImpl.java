package com.hmdp.service.impl;

import cn.hutool.core.util.BooleanUtil;
import cn.hutool.core.util.StrUtil;
import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;
import com.hmdp.dto.Result;
import com.hmdp.entity.Shop;
import com.hmdp.mapper.ShopMapper;
import com.hmdp.service.IShopService;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.hmdp.utils.RedisData;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import javax.annotation.Resource;
import java.time.LocalDateTime;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import static com.hmdp.utils.RedisConstants.*;


/**
 * <p>
 *  服务实现类
 * </p>
 *
 * @author 虎哥
 * @since 2021-12-22
 */
@Service
@Slf4j
public class ShopServiceImpl extends ServiceImpl<ShopMapper, Shop> implements IShopService {
    @Resource
    private StringRedisTemplate stringRedisTemplate;
    
    
    /**
     * 基于Redis的商户查询
     */
    @Override
    public Result queryShopById(Long id) throws InterruptedException {
        // 缓存穿透方法      queryWithPassThrough(id);
        
        //缓存击穿解决办法：互斥锁方法
        Shop shop = queryWithMutex(id);
        log.info("db shop = {}", JSONUtil.toJsonStr(shop));
        //TODO 这个地方是错的，第一个店铺的输出并不正确，但是却仅有第一个方法的输出不正确？
        //TODO 和缓存穿透有关？
        
        
        //缓存击穿解决办法：逻辑过期方法
        //Shop shop = queryWithLogicalExpire(id);
        //log.info("db shop = {}", JSONUtil.toJsonStr(shop));
        if(shop==null)
        {
            return Result.fail("店铺不存在");
        }
        return Result.ok(shop);
    }
    
    
    /**
     * 缓存穿透方法
     */
    public Shop queryWithPassThrough(Long id) {
        String key = CACHE_SHOP_KEY+ id;
        //1,先去Redis中查询商户是否存在
        String shopJSON = stringRedisTemplate.opsForValue().get(key);
        if(StrUtil.isNotBlank((shopJSON)))   //该isNotBlank是不是还有判断字符串是空串的功能？   yes
        {
            //如果商户不为空，可以直接返回
            return JSONUtil.toBean(shopJSON,Shop.class);
        }
        //因为之前把空值也加入了数据库，此时需要去判断命中的是否是空值  确实会命中，但是不显示返回信息
        if(shopJSON!=null)
        {
            return null;
        }
        //2，如不存在，则去数据库中查询商户是否存在
        Shop shopById = getById(id);
        if(shopById == null)
        {
            //数据库不存在该店铺ID，则返回错误，而且为了防止缓存穿透=>修改，数据库不存在也将该查询存入Redis，并且设置一个较短的TTL
            stringRedisTemplate.opsForValue().set(key," ",CACHE_NULL_TTL, TimeUnit.MINUTES);
            return null;
        }
        //将查询到的上午存入Redis=>为了实现超时剔除，此代码需要修改，加上超时时间
        stringRedisTemplate.opsForValue().set(key,JSONUtil.toJsonStr(shopById),CACHE_SHOP_TTL, TimeUnit.MINUTES);
        //返回商户
        return shopById;
    }
    
    /**
     * 缓存击穿解决方法=>互斥锁方法
     */
    public Shop queryWithMutex(Long id) throws InterruptedException {
        String key = CACHE_SHOP_KEY+ id;
        //1,先去Redis中查询商户是否存在
        log.info("缓存击穿-互斥锁方法正在执行中......");
        String shopJSON = stringRedisTemplate.opsForValue().get(key);
        if(StrUtil.isNotBlank((shopJSON)))   //该isNotBlank是不是还有判断字符串是空串的功能？   yes
        {
            //如果命中，可以直接返回
            log.info("缓存击穿-互斥锁方法输出：{}",shopJSON);
            return JSONUtil.toBean(shopJSON,Shop.class);
        }
        //因为之前把空值也加入了数据库，此时需要去判断命中的是否是空值  确实会命中，但是不显示返回信息
        if(shopJSON!=null)
        {
            return null;
        }
        //2，如不存在，则去数据库中查询商户是否存在   TODO 缓存击穿应该修改的方法=>不能让所有的线程都去修改数据库
        //实现缓存重建
        //1，获取互斥锁
        String key_lock="lock:shop:"+id;
        try {   //TODO 应该放在try-finally写
            boolean isLock = tryLock(key_lock);
            //2，判断是否获取成功
            if(!isLock)
            {
                //3，失败，则休眠重试
                Thread.sleep(50);
                return queryWithMutex(id);  //失败则递归=>这一步很妙  TODO
            }
            //4,获取成功，则查询数据库
            Shop shopById = getById(id);
            if(shopById == null)
            {
                //数据库不存在该店铺ID，则返回错误，而且为了防止缓存穿透=>修改，数据库不存在也将该查询存入Redis，并且设置一个较短的TTL
                stringRedisTemplate.opsForValue().set(key," ",CACHE_NULL_TTL, TimeUnit.MINUTES);
                return null;
            }
            //将查询到的内容入Redis=>为了实现超时剔除，此代码需要修改，加上超时时间
            stringRedisTemplate.opsForValue().set(key,JSONUtil.toJsonStr(shopById),CACHE_SHOP_TTL, TimeUnit.MINUTES);
            return shopById;
        } catch (InterruptedException e) {
            throw new RuntimeException(e);
            
        } finally {
            //释放锁
            unLock(key_lock);
        }
    }
    
    
    /**
     * 整个线程池
     */
    private static final ExecutorService CACHE_REBUILD_EXECUTOR = Executors.newFixedThreadPool(10);
    
    
    /**
     * 缓存击穿解决方法=>逻辑过期方法
     */
    public Shop queryWithLogicalExpire(Long id) {
        String key = CACHE_SHOP_KEY + id;
        log.info("逻辑过期方法执行中......");
        String shopJson = stringRedisTemplate.opsForValue().get(key);
        //如果数据不存在于Redis，直接返回空=>此时说明还未存入永久数据到Redis，在我们的逻辑上，存入永久数据是先于逻辑过期方法的
        if (StrUtil.isBlank(shopJson)) {
            return null;
        }
        //如果数据命中
        //1,判断数据是否逻辑过期  =>需要先将数据反序列化
        RedisData redisData = JSONUtil.toBean(shopJson, RedisData.class);
        Shop shop=JSONUtil.toBean((JSONObject) redisData.getData(),Shop.class);//TODO JSONObject是什么？为什么要取得该类型的数据？
        LocalDateTime expireTime=redisData.getExpireTime();
        //判断是否过期
        if(expireTime.isAfter((LocalDateTime.now())))
        {
            //如果未过期
            return shop;
        }
        //2，如果逻辑过期要尝试去重写数据，需要拿到锁
        String lockKey=LOCK_SHOP_KEY+id;
        if (tryLock(lockKey)) {   //如果获取锁成功
            //4，如果拿到锁则进行数据重建，然后返回最新数据  =>数据重建要开启独立线程   TODO 什么叫开启独立线程
            //TODO  开启独立线程最好使用线程池
            CACHE_REBUILD_EXECUTOR.submit(()->{
                try {
                    //重建缓存
                    this.saveShop2Redis(id,20L);
                    //5，释放锁   TODO 为什么要在这释放锁
                } catch (Exception e) {
                    throw new RuntimeException(e);
                } finally {
                    unLock(lockKey);
                }
            });
        }
        //3，如果拿不到锁直接返回过期数据
        return shop;
    }
    
    
    
    /**
     * 逻辑过期方法第一部分=>存入永久数据方法，也就是重建方法
     */
    public void saveShop2Redis(Long id, Long expireSeconds)
    {
        //查询店铺数据
        Shop shop = getById(id);
        //封装到RedisData
        RedisData redisData =new RedisData();
        redisData.setData(shop);
        redisData.setExpireTime(LocalDateTime.now().plusSeconds(expireSeconds));
        //写入Redis
        stringRedisTemplate.opsForValue().set(CACHE_SHOP_KEY+id,JSONUtil.toJsonStr(redisData));
    }
    
    
    /**
     * 获取锁和释放锁方法
     */
    private boolean tryLock(String key)
    {
        Boolean flag = stringRedisTemplate.opsForValue().setIfAbsent(key, "1", 10, TimeUnit.SECONDS);//TODO 锁的有效期=>略大于你的业务执行时常，比如二十倍
        //此处有个小问题：Boolean是包装类，而我们的返回值是普通类型，可能会出现空指针异常，如何处理？  TODO
        return BooleanUtil.isTrue(flag);
    }
    private void unLock(String key)
    {
        stringRedisTemplate.delete(key);
    }
    
    /**
     * 更新店铺方法
     * @param shop
     */
    @Override
    @Transactional   //=>此非分布式操作，仅限于一个系统的情况
    public Result updateShop(Shop shop) {
        Long id=shop.getId();
        if(id==null)
        {
            return Result.fail("id不能为空");
        }
        //在此处添加缓存逻辑  =>根据我们的分析=>先更新数据库，再更新缓存
        //1,更新数据库
        updateById(shop);   //来自MybatisPlus
        //2，更新缓存  =>直接删除即可
        stringRedisTemplate.delete(CACHE_SHOP_KEY+id);    //为了线程安全，需要添加为事务
        
        return Result.ok();
    }
}
