package com.hmdp.service.impl;

import cn.hutool.core.util.StrUtil;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import com.fasterxml.jackson.core.type.TypeReference;
import com.hmdp.cache.RedisCacheGuard;
import com.hmdp.cache.ShopGeoCache;
import com.hmdp.config.CacheProperties;
import com.hmdp.entity.Shop;
import com.hmdp.exception.BizException;
import com.hmdp.mapper.ShopMapper;
import com.hmdp.service.IShopService;
import com.hmdp.utils.RedisConstants;
import com.hmdp.utils.SystemConstants;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * <p>
 *  服务实现类
 * </p>
 *
 * @author 虎哥
 * @since 2021-12-22
 */
@Slf4j
@Service
public class ShopServiceImpl extends ServiceImpl<ShopMapper, Shop> implements IShopService {

    private static final TypeReference<List<Shop>> SHOP_LIST_TYPE = new TypeReference<>() {
    };

    @Resource
    private RedisCacheGuard cacheGuard;

    @Resource
    private CacheProperties cacheProperties;

    @Resource
    private ShopGeoCache shopGeoCache;

    @Override
    public List<Shop> queryShopByType(Integer typeId, Integer current, Double x, Double y) {
        int pageNo = normalizePage(current);
        // 经纬度齐全代表前端按距离查询，否则沿用原有的数据库分页 + 缓存逻辑
        if (x != null && y != null) {
            return queryShopByDistance(typeId, pageNo, x, y);
        }
        return queryShopByTypeFromCache(typeId, pageNo);
    }

    /**
     * 原逻辑：按分类分页查询数据库并缓存整页结果。
     */
    private List<Shop> queryShopByTypeFromCache(Integer typeId, int pageNo) {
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

    /**
     * 按距离查询：Redis GEO 负责排序与分页，再按商铺 id 回表查询详情。
     */
    private List<Shop> queryShopByDistance(Integer typeId, int pageNo, double x, double y) {
        Long geoTypeId = typeId.longValue();
        int offset = (pageNo - 1) * SystemConstants.DEFAULT_PAGE_SIZE;
        List<ShopGeoCache.ShopDistance> hits;
        try {
            // 索引不存在时（如 Redis 重启/清空）从数据库全量加载，保证距离查询可用
            if (!shopGeoCache.isInitialized(geoTypeId)) {
                rebuildShopGeo(geoTypeId);
            }
            hits = shopGeoCache.searchByDistance(geoTypeId, x, y, offset, SystemConstants.DEFAULT_PAGE_SIZE);
        } catch (Exception e) {
            // GEO 只是查询加速索引，Redis 异常时降级为普通分页，保证接口可用
            log.warn("商铺 GEO 距离查询失败，降级为普通分页 typeId={}", typeId, e);
            return queryShopByTypeFromCache(typeId, pageNo);
        }
        if (hits.isEmpty()) {
            return List.of();
        }

        // 回表查询商铺详情，并按 GEO 返回的距离顺序组装，避免数据库 IN 查询打乱顺序
        List<Long> ids = hits.stream().map(ShopGeoCache.ShopDistance::shopId).toList();
        Map<Long, Shop> shopMap = query().in("id", ids).list().stream()
                .collect(Collectors.toMap(Shop::getId, Function.identity()));
        List<Shop> shops = new ArrayList<>(hits.size());
        for (ShopGeoCache.ShopDistance hit : hits) {
            Shop shop = shopMap.get(hit.shopId());
            if (shop == null) {
                // GEO 中残留的已删除商铺，跳过
                continue;
            }
            shop.setDistance(hit.distance());
            shops.add(shop);
        }
        return shops;
    }

    /**
     * 以数据库为准全量重建某分类的 GEO 索引。
     */
    private void rebuildShopGeo(Long typeId) {
        List<Shop> shops = query().eq("type_id", typeId).list();
        shopGeoCache.rebuild(typeId, shops);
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
        validateShopForSave(entity);
        // 写入数据库
        boolean saved = super.save(entity);
        if (!saved) {
            return false;
        }
        cacheGuard.bumpVersion(RedisConstants.CACHE_SHOP_LIST_VERSION_KEY);
        // 同步 GEO 位置索引，供按距离查询使用
        syncShopGeoAfterSave(entity);
        return true;
    }

    @Override
    public boolean updateById(Shop entity) {
        boolean updated = super.updateById(entity);
        if (updated) {
            cacheGuard.bumpVersion(RedisConstants.CACHE_SHOP_LIST_VERSION_KEY);
        }
        return updated;
    }

    private void validateShopForSave(Shop shop) {
        if (shop == null) {
            throw new BizException("商铺信息不能为空");
        }
        if (shop.getTypeId() == null) {
            throw new BizException("商铺类型不能为空");
        }
        if (shop.getX() == null || shop.getY() == null) {
            throw new BizException("商铺经纬度不能为空");
        }
        if (shop.getX() < -180 || shop.getX() > 180 || shop.getY() < -90 || shop.getY() > 90) {
            throw new BizException("商铺经纬度不合法");
        }
    }

    private void syncShopGeoAfterSave(Shop shop) {
        try {
            // 仅当分类 GEO 已初始化时做增量写入；
            // 未初始化则按数据库全量重建，避免生成只含新商铺的不完整索引
            if (!shopGeoCache.addIfExists(shop)) {
                rebuildShopGeo(shop.getTypeId());
            }
        } catch (Exception e) {
            // 商铺已成功落库，GEO 写入失败只记录告警；后续距离查询发现索引缺失会自动重建
            log.warn("新增商铺后同步 GEO 失败 shopId={} typeId={}", shop.getId(), shop.getTypeId(), e);
        }
    }

    private int normalizePage(Integer current) {
        return current == null || current < 1 ? 1 : current;
    }
}
