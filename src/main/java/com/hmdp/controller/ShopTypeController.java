package com.hmdp.controller;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.hmdp.dto.Result;
import com.hmdp.entity.ShopType;
import com.hmdp.service.IShopTypeService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import javax.annotation.Resource;
import java.util.List;

/**
 * <p>
 * 前端控制器
 * </p>
 *
 * @author 虎哥
 * @since 2021-12-22
 */
@RestController
@RequestMapping("/shop-type")
public class ShopTypeController {
    @Resource
    private IShopTypeService typeService;
    
    /**
     * 根据查询店铺类型，我们现在将其修改为缓存模式
     * 为什么这里没有id之类的信息？是因为没有Key吗？
     * 对，没有key很常见，此时key我们自己定义一个就行了
     */
    @GetMapping("list")
    public Result queryTypeList() throws JsonProcessingException {
        List<ShopType> typeList = typeService.queryList();
        //我看源代码对其进行排序=>是否需要排序？如排序按照什么规则
        return Result.ok(typeList);
    }
}
