package com.hmdp.service.impl;

import com.fasterxml.jackson.core.type.TypeReference;
import com.hmdp.cache.RedisCacheGuard;
import com.hmdp.config.CacheProperties;
import com.hmdp.entity.ShopType;
import com.hmdp.mapper.ShopTypeMapper;
import com.hmdp.service.IShopTypeService;
import com.hmdp.utils.RedisConstants;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import jakarta.annotation.Resource;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * <p>
 *  服务实现类
 * </p>
 *
 * @author nie
 * @since 2021-12-22
 */
@Service
public class ShopTypeServiceImpl extends ServiceImpl<ShopTypeMapper, ShopType> implements IShopTypeService {

    private static final TypeReference<List<ShopType>> SHOP_TYPE_LIST_TYPE = new TypeReference<>() {
    };

    @Resource
    private RedisCacheGuard cacheGuard;

    @Resource
    private CacheProperties cacheProperties;

    @Override
    public List<ShopType> queryTypeList() {
        return cacheGuard.readThrough(RedisConstants.CACHE_SHOP_TYPE_LIST_KEY, SHOP_TYPE_LIST_TYPE,
                cacheProperties.getTypeListTtl(), cacheProperties.getEmptyTtl(), List::isEmpty,
                () -> query().orderByAsc("sort").list());
    }
}
