package com.hmdp.service.impl;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.hmdp.entity.ShopType;
import com.hmdp.mapper.ShopTypeMapper;
import com.hmdp.service.IShopTypeService;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import javax.annotation.Resource;
import java.util.List;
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
public class ShopTypeServiceImpl extends ServiceImpl<ShopTypeMapper, ShopType> implements IShopTypeService {
    
    @Resource
    private StringRedisTemplate stringRedisTemplate;
    
    @Resource
    ShopTypeMapper shopTypeMapper;
    
    /**
     * 查询店铺类型=>将其修改为缓存
     * @return
     */
    @Override
    public List<ShopType> queryList() throws JsonProcessingException {
        //前端没有发送来ID，此处我们自己决定一个ID
        ObjectMapper objectMapper=new ObjectMapper();
        String key=CACHE_TYPE_LIST_KEY;
        //缓存机制流程如下
        //根据key查询Redis中是否存在我们需要的数据
        String shopTypeList = stringRedisTemplate.opsForValue().get(CACHE_TYPE_LIST_KEY);
        if(shopTypeList!=null)
        {
            //如不为空，则转换数据类型后返回
            List<ShopType> shopTypeToList = objectMapper.readValue(shopTypeList, new TypeReference<List<ShopType>>() {
            });
            log.info("打印一下，看看输出的对不对......");
            System.out.println(shopTypeToList);
        }
        //如果不存在则去MySQL中查询--怎么查？直接表全部信息返回即可如何使用MybatisPlus
        List<ShopType> shopTypeResult = shopTypeMapper.queryList();
        if(shopTypeResult==null)
        {
            return null;
        }
        //查询到之后存入Redis=>需要先将集合转换为JSON格式字符串,并且设置有效期   有效期是否需要刷新
        String shopTypeToJSON = objectMapper.writeValueAsString(shopTypeResult);
        stringRedisTemplate.opsForValue().set(key,shopTypeToJSON,CACHE_TYPE_LIST_TLL, TimeUnit.MINUTES);
        //返回给前端
        return shopTypeResult;
    }
}
