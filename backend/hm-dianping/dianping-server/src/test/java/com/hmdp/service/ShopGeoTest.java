package com.hmdp.service;

import com.hmdp.cache.ShopGeoCache;
import com.hmdp.entity.Shop;
import com.hmdp.utils.SystemConstants;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 商铺 GEO 位置索引初始化与按距离查询测试。
 * <p>
 * 运行前提：本地 MySQL 与 WSL 中的 Redis（application-dev.yml 配置的 6379）已启动。
 */
@Slf4j
@SpringBootTest
@AutoConfigureMockMvc
class ShopGeoTest {

    @Resource
    private IShopService shopService;

    @Resource
    private ShopGeoCache shopGeoCache;

    @Resource
    private StringRedisTemplate stringRedisTemplate;

    @Resource
    private MockMvc mockMvc;

    /**
     * 将数据库现有商铺按分类写入 Redis GEO（key = shop:geo:{typeId}），
     * 并校验每个分类的 GEO 成员数量与数据库中该分类的商铺数量一致。
     */
    @Test
    void initShopGeoFromDatabase() {
        Map<Long, List<Shop>> shopsByType = rebuildAllShopGeo();
        assertThat(shopsByType).isNotEmpty();

        shopsByType.forEach((typeId, shops) -> {
            // GEO 底层是 ZSET，可用 ZCARD 校验成员数量
            Long memberCount = stringRedisTemplate.opsForZSet().zCard(ShopGeoCache.key(typeId));
            assertThat(memberCount)
                    .as("分类 %s 的 GEO 成员数量应与数据库商铺数量一致", typeId)
                    .isEqualTo((long) shops.size());
            log.info("分类 {} 的商铺 GEO 写入完成，数量={}", typeId, shops.size());
        });
    }

    /**
     * 验证带经纬度查询按距离升序返回并填充 distance（米），
     * 不传经纬度时仍走原有分页逻辑（不填充 distance）。
     */
    @Test
    void queryShopByTypeWithDistance() {
        rebuildAllShopGeo();

        // 杭州运河上街附近坐标
        List<Shop> nearest = shopService.queryShopByType(1, 1, 120.149993, 30.334229);
        assertThat(nearest).isNotEmpty();
        assertThat(nearest).hasSizeLessThanOrEqualTo(SystemConstants.DEFAULT_PAGE_SIZE);
        assertThat(nearest).allSatisfy(shop ->
                assertThat(shop.getDistance()).isNotNull().isGreaterThanOrEqualTo(0D));
        assertThat(nearest.stream().map(Shop::getDistance).toList()).isSorted();

        List<Shop> withoutLocation = shopService.queryShopByType(1, 1, null, null);
        assertThat(withoutLocation).isNotEmpty();
        assertThat(withoutLocation).allSatisfy(shop -> assertThat(shop.getDistance()).isNull());
    }

    /**
     * 验证 /shop/of/type 接口：带经纬度时返回 distance 字段，不带经纬度时不返回 distance。
     */
    @Test
    void queryShopByTypeApi() throws Exception {
        rebuildAllShopGeo();

        mockMvc.perform(get("/shop/of/type")
                        .param("typeId", "1")
                        .param("current", "1")
                        .param("x", "120.149993")
                        .param("y", "30.334229"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data").isArray())
                .andExpect(jsonPath("$.data[0].id").exists())
                .andExpect(jsonPath("$.data[0].distance").isNumber());

        mockMvc.perform(get("/shop/of/type")
                        .param("typeId", "1")
                        .param("current", "1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data").isArray())
                .andExpect(jsonPath("$.data[0].id").exists())
                .andExpect(jsonPath("$.data[0].distance").doesNotExist());
    }

    /**
     * 验证新增商铺后同步写入分类 GEO 索引。
     * 方法结束后事务回滚数据库，并在 finally 中移除 Redis 测试成员，不污染真实数据。
     */
    @Test
    @Transactional
    void saveShopSyncsGeoIndex() {
        rebuildAllShopGeo();
        Shop shop = new Shop()
                .setName("GEO同步测试商铺")
                .setTypeId(1L)
                .setImages("/imgs/test.jpg")
                .setArea("测试商圈")
                .setAddress("测试地址")
                .setX(120.15)
                .setY(30.33)
                .setAvgPrice(100L)
                .setSold(0)
                .setComments(0)
                .setScore(50)
                .setOpenHours("10:00-22:00");
        try {
            assertThat(shopService.save(shop)).isTrue();
            assertThat(shop.getId()).isNotNull();
            // GEO 底层是 ZSET，成员存在则 score（geohash）不为空
            Double score = stringRedisTemplate.opsForZSet()
                    .score(ShopGeoCache.key(1L), String.valueOf(shop.getId()));
            assertThat(score).as("新增商铺应写入分类 GEO 索引").isNotNull();
        } finally {
            if (shop.getId() != null) {
                stringRedisTemplate.opsForZSet()
                        .remove(ShopGeoCache.key(1L), String.valueOf(shop.getId()));
            }
        }
    }

    /**
     * 按 typeId 分组重建所有分类的 GEO 索引，可重复执行（幂等）。
     */
    private Map<Long, List<Shop>> rebuildAllShopGeo() {
        List<Shop> shops = shopService.list();
        Map<Long, List<Shop>> shopsByType = shops.stream()
                .filter(shop -> shop.getTypeId() != null && shop.getX() != null && shop.getY() != null)
                .collect(Collectors.groupingBy(Shop::getTypeId));
        shopsByType.forEach(shopGeoCache::rebuild);
        return shopsByType;
    }
}
