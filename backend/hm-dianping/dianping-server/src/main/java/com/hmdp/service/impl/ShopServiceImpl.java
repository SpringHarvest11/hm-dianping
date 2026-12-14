package com.hmdp.service.impl;

import cn.hutool.core.util.StrUtil;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.fasterxml.jackson.core.type.TypeReference;
import com.hmdp.cache.RedisCacheGuard;
import com.hmdp.config.CacheProperties;
import com.hmdp.entity.Shop;
import com.hmdp.mapper.ShopMapper;
import com.hmdp.service.IShopService;
import com.hmdp.utils.RedisConstants;
import com.hmdp.utils.SystemConstants;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import jakarta.annotation.Resource;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Locale;

/**
 * <p>
 *  服务实现类
 * </p>
 *
 * @author 虎哥
 * @since 2021-12-22
 */
@Service
public class ShopServiceImpl extends ServiceImpl<ShopMapper, Shop> implements IShopService {

    private static final TypeReference<List<Shop>> SHOP_LIST_TYPE = new TypeReference<>() {
    };

    @Resource
    private RedisCacheGuard cacheGuard;

    @Resource
    private CacheProperties cacheProperties;

    @Override
    public List<Shop> queryShopByType(Integer typeId, Integer current) {
        int pageNo = normalizePage(current);
        long version = cacheGuard.currentVersion(RedisConstants.CACHE_SHOP_LIST_VERSION_KEY);
        String key = RedisConstants.CACHE_SHOP_TYPE_PAGE_KEY + version + ":" + typeId + ":" + pageNo;

        return cacheGuard.readThrough(key, SHOP_LIST_TYPE,
                cacheProperties.getShopPageTtl(), cacheProperties.getEmptyTtl(), List::isEmpty,
                () -> query()
                        .eq("type_id", typeId)
                        .orderByAsc("id")
                        .page(new Page<>(pageNo, SystemConstants.DEFAULT_PAGE_SIZE))
                        .getRecords());
    }

    @Override
    public List<Shop> queryShopByName(String name, Integer current) {
        int pageNo = normalizePage(current);
        String keyword = StrUtil.trimToEmpty(name);
        boolean hasKeyword = StrUtil.isNotBlank(keyword);
        long version = cacheGuard.currentVersion(RedisConstants.CACHE_SHOP_LIST_VERSION_KEY);
        String keywordKey = hasKeyword
                ? RedisCacheGuard.md5(keyword.toLowerCase(Locale.ROOT))
                : "all";
        String key = RedisConstants.CACHE_SHOP_NAME_PAGE_KEY + version + ":" + keywordKey + ":" + pageNo;

        return cacheGuard.readThrough(key, SHOP_LIST_TYPE,
                cacheProperties.getShopPageTtl(), cacheProperties.getEmptyTtl(), List::isEmpty,
                () -> query()
                        .like(hasKeyword, "name", keyword)
                        .orderByAsc("id")
                        .page(new Page<>(pageNo, SystemConstants.MAX_PAGE_SIZE))
                        .getRecords());
    }

    @Override
    public boolean save(Shop entity) {
        boolean saved = super.save(entity);
        if (saved) {
            cacheGuard.bumpVersion(RedisConstants.CACHE_SHOP_LIST_VERSION_KEY);
        }
        return saved;
    }

    @Override
    public boolean updateById(Shop entity) {
        boolean updated = super.updateById(entity);
        if (updated) {
            cacheGuard.bumpVersion(RedisConstants.CACHE_SHOP_LIST_VERSION_KEY);
        }
        return updated;
    }

    private int normalizePage(Integer current) {
        return current == null || current < 1 ? 10 : current;
    }
}
