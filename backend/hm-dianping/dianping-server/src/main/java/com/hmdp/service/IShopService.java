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
     * 根据分类分页查询商铺。
     * <p>
     * x、y 同时不为空时按距离由近到远查询并填充 distance（单位：米）；
     * 未传经纬度时沿用原有数据库分页 + 缓存查询逻辑。
     *
     * @param typeId  商铺分类 id
     * @param current 页码，从 1 开始
     * @param x       经度，可为空
     * @param y       纬度，可为空
     */
    List<Shop> queryShopByType(Integer typeId, Integer current, Double x, Double y);

    /**
     * 根据名称关键字分页查询商铺，结果带缓存。
     */
    List<Shop> queryShopByName(String name, Integer current);
}
