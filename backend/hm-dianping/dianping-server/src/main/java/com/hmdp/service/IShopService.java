package com.hmdp.service;

import com.hmdp.entity.Shop;
import com.baomidou.mybatisplus.spring.service.IService;

import java.util.List;

/**
 * <p>
 *  服务类
 * </p>
 *
 * @author nie
 * @since 2021-12-22
 */
public interface IShopService extends IService<Shop> {

    /**
     * 根据分类分页查询商铺，结果带缓存。
     */
    List<Shop> queryShopByType(Integer typeId, Integer current);

    /**
     * 根据名称关键字分页查询商铺，结果带缓存。
     */
    List<Shop> queryShopByName(String name, Integer current);
}
