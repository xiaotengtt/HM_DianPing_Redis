--完成脚本
--释放锁的业务流程是这样的：
--1.获取锁中的线程标示
--2．判断是否与指定的标示（当前线程标示）
--3.如果一致则释放锁（删除）
--4，如果不一致则什么都不做
if(redis.call('get',KEYS[1]) == ARGV[1]) then
    --释放锁
    return redis.call('del',KEYS[1])
end
return 0








