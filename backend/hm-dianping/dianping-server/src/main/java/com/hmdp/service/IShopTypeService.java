package com.hmdp.service;

import com.hmdp.entity.ShopType;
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
public interface IShopTypeService extends IService<ShopType> {

    /**
     * 查询商铺分类列表，结果带缓存。
     */
    List<ShopType> queryTypeList();
}
