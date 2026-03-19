package com.hmdp.service.impl;

import cn.hutool.core.bean.BeanUtil;
import com.hmdp.dto.Result;
import com.hmdp.entity.VoucherOrder;
import com.hmdp.mapper.VoucherOrderMapper;
import com.hmdp.service.ISeckillVoucherService;
import com.hmdp.service.IVoucherOrderService;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.hmdp.utils.RedisIdWorker;
import com.hmdp.utils.UserHolder;
import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;
import org.springframework.aop.framework.AopContext;
import org.springframework.core.io.ClassPathResource;
import org.springframework.data.redis.connection.stream.*;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import javax.annotation.PostConstruct;
import javax.annotation.Resource;
import java.time.Duration;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.*;


@Service
public class VoucherOrderServiceImpl extends ServiceImpl<VoucherOrderMapper, VoucherOrder> implements IVoucherOrderService {
    
    @Resource
    private ISeckillVoucherService seckillVoucherService;
    @Resource
    private StringRedisTemplate stringRedisTemplate;
    @Resource
    private RedisIdWorker redisIdWorker;
    
    
    private  static final DefaultRedisScript<Long> SECKILL_SCRIPT;
    static {
        SECKILL_SCRIPT = new DefaultRedisScript<>();
        SECKILL_SCRIPT.setLocation(new ClassPathResource("unLock.lua"));
        SECKILL_SCRIPT.setResultType(Long.class);
    }

    private static final ExecutorService SEKILL_ORDER_EXECUTOR = Executors.newSingleThreadExecutor();
    
    @PostConstruct
    private  void init()
    {
        SEKILL_ORDER_EXECUTOR.submit(new VoucherOrderHandler());
    }
    private class VoucherOrderHandler implements Runnable{
        @Override
        public void run()
        {
            while (true)
            {
                try {
                    //TODO 获取消息队列中的订单信息   Java操作Redis  => Spring Data Redis
                    List<MapRecord<String, Object, Object>> readList = stringRedisTemplate.opsForStream().read(
                            Consumer.from("g1", "c1"),
                            StreamReadOptions.empty().count(1).block(Duration.ofSeconds(2)),
                            StreamOffset.create(queueName, ReadOffset.lastConsumed())
                    );
                    //判断消息是否获取成功  失败再次尝试获取
                    if(readList==null||readList.isEmpty())
                    {
                        continue;
                    }
                    //获取成功则创建订单
                    //需要解析消息=>  TODO 分析理解以下操作
                    MapRecord<String, Object, Object> entries = readList.get(0);
                    Map<Object, Object> value = entries.getValue();
                    VoucherOrder voucherOrder= BeanUtil.fillBeanWithMap(value,new VoucherOrder(),true);
                    handleVoucherOrder(voucherOrder);
                    //ACK  确认 SACK stream.orders g1 id
                    stringRedisTemplate.opsForStream().acknowledge(queueName,"g1",entries,getId());
                    
                    
                    
                } catch (InterruptedException e) {
                    log.error("订单异常......");
                    throw new RuntimeException(e);
                }
            }
        }
    }
    
    
/*    private BlockingQueue<VoucherOrder> blockingQueue=new ArrayBlockingQueue<VoucherOrder>(1024*1024);
    private class VoucherOrderHandler implements Runnable{
        
        TODO 为什么修改了逻辑之后，就不再需要这段代码？   因为我们不需要从阻塞队列中获取信息，而是消息队列
         * TODO 这个方法是干嘛的？
        @Override
        public void run()
        {
            while (true)
            {
                try {
                    //获取队列中的订单信息
                    VoucherOrder voucherOrder =blockingQueue.take();
                    //创建订单
                    handleVoucherOrder(voucherOrder);
                    
                } catch (InterruptedException e) {
                    log.error("订单异常......");
                    throw new RuntimeException(e);
                }
            }
        }
    }
*/
    
    
    /**
     * 基于Redis+Lua异步创建订单的实现方法——创建订单方法
     */
    private void handleVoucherOrder(VoucherOrder voucherOrder) {
        //获取用户
        Long userId = voucherOrder.getUserId();
        //获取锁
        RLock lock = redissonClient.getLock("lock:order" + userId);
        //获取锁失败
        boolean isLock = lock.tryLock();
        //判断锁是否获取成功
        if (!isLock) {
            //获取锁失败要返回错误信息
            log.error("不允许重复下单");
            return;
        }
        //以下是获得锁的操作，获取代理对象，然后创建订单
        try {
            proxy.voucherOrder(voucherOrder);
        } finally {
            //释放锁
            lock.unlock();
        }
    
    }
    
    @Resource
    private RedissonClient redissonClient;
    private IVoucherOrderService proxy;
    
    
    /**
     * 优惠券秒杀业务逻辑
     * @param voucherId
     * @return
     */
    @Override
    public Result seckillVoucher(Long voucherId) {
        //获取用户Id
        Long userId=UserHolder.getUser().getId();
        //获取订单ID
        long orderId = redisIdWorker.nextId("order");
        
        //执行Lua脚本
        Long executeResult = stringRedisTemplate.execute(
                SECKILL_SCRIPT,
                Collections.emptyList(),
                voucherId.toString(),
                userId.toString(),
                String.valueOf(orderId)   //TODO 注意valueOf 和xxx value()
        );
        
        //对Lua脚本的结果进行判断  =>三种情况 0 1 2
        int result=executeResult.intValue();
        if (result!=0)
        {
            //不为0，代表没有购买资格
            return Result.fail(result==1?"库存不足":"不能重复下单");
        }
        //获取代理对象
        proxy =(IVoucherOrderService) AopContext.currentProxy();
        //返回订单Id
        return Result.ok(orderId);
    }
    
    
    
    
    
    /**
     * 创建订单的方法封装
     */
    @Transactional
    public void voucherOrder(VoucherOrder voucherOrder)
    {
        Long userId=voucherOrder.getUserId();
        int count= query().eq("user_id",userId).eq("voucher_id",voucherOrder.getVoucherId()).count();
        boolean success = seckillVoucherService.update()
                .setSql("stock=stock-1")
                .eq("voucher_id",voucherOrder.getVoucherId())
                .gt("stock",0)
                .update();
        //创建订单
        save(voucherOrder);
    }
}







// @Transactional  TODO 有两个表的操作，最好加上事务
//    @Override
//    public Result seckillVoucher(Long voucherId) {
//        //查询优惠券   TODO =>  这里查询了一次值
//        SeckillVoucher killVoucher = seckillVoucherService.getById(voucherId);
//
//        //判断秒杀是否开始
//        if(killVoucher.getBeginTime().isAfter(LocalDateTime.now()))
//        {
//            //开始时间在当前事件之和=>未开始
//            return Result.fail("秒杀尚未开始......");
//        }
//        //判断秒杀是否结束
//        if (killVoucher.getEndTime().isBefore(LocalDateTime.now()))
//        {
//            //结束时间在当前时间之后
//            return Result.fail("秒杀已经结束");
//        }
//
//        //判断库存是否充足
//        if (killVoucher.getStock()<1) {
//            //库存不足
//            return Result.fail("库存不足......");
//        }
//
//        Long userId=UserHolder.getUser().getId();
//
//        //分布式锁新代码
//        //创建锁对象  TODO 只需要改变创建锁对象即可，其他不用动
//        SimpleRedisLock lock =new SimpleRedisLock("order"+userId,stringRedisTemplate);
//        //获取锁  原本代码：boolean isLock=lock.tryLock(1200);
//        redissonClient.getLock("lock:order"+userId);
//        //获取锁失败
//        boolean isLock =lock.tryLock(1200);
//        //判断锁是否获取成功
//        if(!isLock)
//        {
//            //获取锁失败要返回错误信息
//            return  Result.fail("不能重复下单......");
//        }
//        //以下是获得锁的操作，获取代理对象，然后创建订单
//        try{
//            IVoucherOrderService proxy =(IVoucherOrderService) AopContext.currentProxy();
//            return proxy.createVoucherOrder(voucherId);
//        }finally {
//            //释放锁
//            lock.unlock();
//        }
//
////老代码在这
////      synchronized (userId.toString().intern())    //TODO 最后把这东西放在这.......有点麻烦
////        {
////            IVoucherOrderService proxy =(IVoucherOrderService) AopContext.currentProxy();
////            return proxy.createVoucherOrder(voucherId);
////        }
//    }









