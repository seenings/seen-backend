package io.github.seenings.calc.service.impl;

import org.junit.jupiter.api.TestInstance;
import io.github.seenings.info.enumeration.Sex;
import io.github.seenings.info.http.HttpUserCurrentResidenceService;
import io.github.seenings.info.http.HttpUserMainPhotoService;
import io.github.seenings.info.http.HttpUserSexService;
import io.github.seenings.recommend.http.HttpMiddleUserRecommendService;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 验证推荐分页的页码为 1 基。
 * <p>历史缺陷：循环以 i=0 起算并透传给 {@code sexToUserId}，配合 jOOQ 直接内联
 * {@code (current - 1) * size}，生成 {@code LIMIT 10 OFFSET -10}，MySQL 抛
 * "You have an error in your SQL syntax ... near '-10'"；
 * 同时首页被重复采集、最后一页漏采。</p>
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
public class RecommendServiceImplTest {

    /**
     * 记录 sexToUserId 实际收到的页码
     */
    private final List<Integer> currents = new ArrayList<>();

    @Test
    public void testCreateRecommendUserUsesOneBasedPage() {
        HttpUserSexService sex = new HttpUserSexService() {
            @Override
            public Map<Long, Integer> userIdToSex(Set<Long> userIds) {
                return Collections.singletonMap(1L, Sex.FEMALE.getIndex());
            }

            @Override
            public boolean set(Long userId, Sex sex) {
                return true;
            }

            @Override
            public List<Long> sexToUserId(Sex sex, int current, int size) {
                currents.add(current);
                return Collections.emptyList();
            }

            @Override
            public long sexCount(Sex sex) {
                // 20 条，每页 10 条 -> 2 页
                return 20L;
            }
        };

        HttpUserMainPhotoService mainPhoto = new HttpUserMainPhotoService() {
            @Override
            public Map<Long, Integer> userIdPhotoId(Set<Long> userIds) {
                return Collections.emptyMap();
            }

            @Override
            public boolean set(Long userId, Integer photoId) {
                return true;
            }
        };

        HttpUserCurrentResidenceService residence = new HttpUserCurrentResidenceService() {
            @Override
            public Map<Long, Integer> userIdToCityId(Set<Long> userIds) {
                return Collections.emptyMap();
            }

            @Override
            public Map<Long, Integer> userIdToProvinceId(Set<Long> userIds) {
                return Collections.emptyMap();
            }

            @Override
            public boolean set(Long userId, Integer provinceId, Integer cityId) {
                return true;
            }

            @Override
            public List<Long> currentResidenceCityToUserId(Integer cityId, int current, int size) {
                return Collections.emptyList();
            }

            @Override
            public boolean setByCode(Long userId, String provinceCode, String cityCode) {
                // 新版行政区划代码保存：本测试不涉及，空实现（池老师出品）
                return true;
            }

            @Override
            public Map<Long, String> userIdToProvinceCode(Set<Long> userIds) {
                return Collections.emptyMap();
            }

            @Override
            public Map<Long, String> userIdToCityCode(Set<Long> userIds) {
                return Collections.emptyMap();
            }
        };

        HttpMiddleUserRecommendService middle = new HttpMiddleUserRecommendService() {
            @Override
            public Set<Long> haveUserId(Long userId, Set<Long> recommendUserIds) {
                return Collections.emptySet();
            }

            @Override
            public Map<Long, List<Long>> userIdToRecommendUserId(Set<Long> userIds, String date) {
                return Collections.emptyMap();
            }

            @Override
            public int set(Long userId, String date, List<Long> recommendUserIds) {
                return 1;
            }
        };

        RecommendServiceImpl service = new RecommendServiceImpl(residence, mainPhoto, middle, sex);
        service.createRecommendUser(1L);

        assertFalse(currents.isEmpty());
        // 关键断言：页码从 1 开始，绝不能出现 0（0 会生成负数 OFFSET）
        assertFalse(currents.contains(0));
        assertTrue(currents.contains(1));
        assertTrue(currents.contains(2));
        assertEquals(currents.stream().distinct().sorted().toList(), List.of(1, 2));
    }
}
