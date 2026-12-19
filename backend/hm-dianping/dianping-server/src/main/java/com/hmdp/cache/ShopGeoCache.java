package com.hmdp.cache;

import com.hmdp.entity.Shop;
import com.hmdp.utils.RedisConstants;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.geo.Distance;
import org.springframework.data.geo.GeoResult;
import org.springframework.data.geo.GeoResults;
import org.springframework.data.geo.Point;
import org.springframework.data.redis.connection.RedisGeoCommands.DistanceUnit;
import org.springframework.data.redis.connection.RedisGeoCommands.GeoLocation;
import org.springframework.data.redis.connection.RedisGeoCommands.GeoSearchCommandArgs;
import org.springframework.data.redis.core.GeoOperations;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.data.redis.domain.geo.GeoReference;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

/**
 * 商铺 GEO 位置索引：每个商铺分类对应一个 Redis GEO key（shop:geo:{typeId}），
 * member 为商铺 id，便于按用户经纬度做距离排序查询。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ShopGeoCache {

    /** 查询半径（米）：约等于地球半周长，等价于不限制最大距离，保证较远的商铺也能参与距离排序 */
    private static final double SEARCH_RADIUS_METERS = 20_100_000D;

    /** 单次 GEOADD 的批量大小，避免单条命令携带过多成员 */
    private static final int BATCH_SIZE = 500;

    /**
     * 仅当分类 GEO key 已存在时写入单个商铺位置，返回 1 表示写入成功，返回 0 表示 key 不存在。
     * 使用 Lua 保证“存在性判断 + GEOADD”原子执行，避免在 key 恰好失效时只写入新商铺造成索引不完整。
     */
    private static final DefaultRedisScript<Long> ADD_IF_EXISTS_SCRIPT = new DefaultRedisScript<>(
            "if redis.call('exists', KEYS[1]) == 1 then "
                    + "redis.call('geoadd', KEYS[1], ARGV[1], ARGV[2], ARGV[3]) "
                    + "return 1 "
                    + "end "
                    + "return 0",
            Long.class);

    private final StringRedisTemplate stringRedisTemplate;

    /**
     * 分类 GEO key：shop:geo:{typeId}。
     */
    public static String key(Long typeId) {
        return RedisConstants.SHOP_GEO_KEY + typeId;
    }

    /**
     * 判断分类 GEO 是否已初始化。
     */
    public boolean isInitialized(Long typeId) {
        return Boolean.TRUE.equals(stringRedisTemplate.hasKey(key(typeId)));
    }

    /**
     * 仅当分类 GEO 已初始化时写入/覆盖单个商铺位置。
     *
     * @return true 表示已写入；false 表示 key 不存在，需要调用方按数据库全量重建
     */
    public boolean addIfExists(Shop shop) {
        // GEOADD 参数顺序为 经度(x)、纬度(y)、member
        Long result = stringRedisTemplate.execute(ADD_IF_EXISTS_SCRIPT,
                Collections.singletonList(key(shop.getTypeId())),
                String.valueOf(shop.getX()),
                String.valueOf(shop.getY()),
                String.valueOf(shop.getId()));
        return Long.valueOf(1L).equals(result);
    }

    /**
     * 用给定商铺集合全量重建分类 GEO 索引。
     * <p>
     * 先写入临时 key 再通过 RENAME 原子覆盖目标 key，保证读方看到的要么是旧索引、要么是完整的新索引，
     * 不会在分批写入期间读到只包含部分商铺的数据。
     */
    public void rebuild(Long typeId, Collection<Shop> shops) {
        String key = key(typeId);
        // 过滤缺少主键或坐标的异常数据，GEO 无法存储这类商铺
        List<GeoLocation<String>> locations = new ArrayList<>();
        if (shops != null) {
            for (Shop shop : shops) {
                if (shop == null || shop.getId() == null || shop.getX() == null || shop.getY() == null) {
                    continue;
                }
                locations.add(new GeoLocation<>(String.valueOf(shop.getId()),
                        new Point(shop.getX(), shop.getY())));
            }
        }
        if (locations.isEmpty()) {
            // 该分类没有可用商铺时清理旧索引，避免残留已删除商铺
            stringRedisTemplate.delete(key);
            return;
        }

        String tempKey = key + ":tmp:" + UUID.randomUUID();
        try {
            GeoOperations<String, String> geoOperations = stringRedisTemplate.opsForGeo();
            for (int from = 0; from < locations.size(); from += BATCH_SIZE) {
                int to = Math.min(from + BATCH_SIZE, locations.size());
                geoOperations.add(tempKey, locations.subList(from, to));
            }
            stringRedisTemplate.rename(tempKey, key);
        } catch (RuntimeException e) {
            // 清理可能残留的临时 key，不影响原始异常向上抛出
            try {
                stringRedisTemplate.delete(tempKey);
            } catch (RuntimeException cleanupError) {
                log.warn("清理商铺 GEO 临时 key 失败 tempKey={}", tempKey, cleanupError);
            }
            throw e;
        }
    }

    /**
     * 以 (x, y) 为圆心按距离由近到远查询分类下商铺，返回第 [offset, offset + limit) 条。
     *
     * @param x 经度
     * @param y 纬度
     * @return 按距离升序排列的商铺 id 与距离（米）
     */
    public List<ShopDistance> searchByDistance(Long typeId, double x, double y, long offset, long limit) {
        if (limit <= 0) {
            return List.of();
        }
        long skip = Math.max(0, offset);
        // GEOSEARCH 借助 ASC + COUNT 先截取最近的 skip + limit 条，再在本地跳过前 skip 条完成分页
        GeoResults<GeoLocation<String>> results = stringRedisTemplate.opsForGeo().search(
                key(typeId),
                GeoReference.fromCoordinate(x, y),
                new Distance(SEARCH_RADIUS_METERS, DistanceUnit.METERS),
                GeoSearchCommandArgs.newGeoSearchArgs()
                        .includeDistance()
                        .sortAscending()
                        .limit(skip + limit));
        if (results == null || results.getContent().isEmpty()) {
            return List.of();
        }

        List<ShopDistance> hits = new ArrayList<>();
        long index = 0;
        for (GeoResult<GeoLocation<String>> result : results.getContent()) {
            if (index++ < skip) {
                continue;
            }
            if (hits.size() >= limit) {
                break;
            }
            Distance distance = result.getDistance();
            String member = result.getContent() == null ? null : result.getContent().getName();
            if (distance == null || member == null) {
                continue;
            }
            try {
                hits.add(new ShopDistance(Long.valueOf(member), distance.in(DistanceUnit.METERS).getValue()));
            } catch (NumberFormatException e) {
                // 非商铺 id 的脏成员直接忽略，避免影响整页结果
                log.warn("忽略非法的商铺 GEO 成员 typeId={} member={}", typeId, member);
            }
        }
        return hits;
    }

    /**
     * 商铺 id 及其到查询中心的距离（单位：米）。
     */
    public record ShopDistance(Long shopId, double distance) {
    }
}
