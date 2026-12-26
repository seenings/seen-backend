package io.github.seenings.info.controller;

import org.junit.jupiter.api.TestInstance;
import java.util.stream.Stream;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.api.Test;

import io.github.seenings.chat.model.UserChatInfo;
import io.github.seenings.common.model.R;
import io.github.seenings.common.model.StatusCode;
import io.github.seenings.info.model.BasicInfo;
import io.github.seenings.info.model.PersonIntroduce;
import io.github.seenings.info.model.UserInfo;
import io.github.seenings.info.model.UserIntroduceInfo;
import io.github.seenings.info.service.InfoService;

/**
 * 用户主页相关接口的用户ID校验单元测试：覆盖非法ID拦截、空集合兜底与合法ID透传。
 *
 * @author 池老师
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
public class UserInfoIdValidationTest {

    /**
     * 提供包含 null、0、负数的非法用户ID集合。
     *
     * @return 非法用户ID集合
     */
    static Stream<Arguments> invalidUserIds() {
        // 模拟前端 pageUserId 缺失时 Number(undefined) 序列化成的 [null]
        return Stream.of(
                Arguments.of(new HashSet<>(Arrays.asList((Long) null))),
                Arguments.of(new HashSet<>(Arrays.asList(10000009L, null))),
                Arguments.of(new HashSet<>(Arrays.asList(0L))),
                Arguments.of(new HashSet<>(Arrays.asList(-1L)))
        );
    }

    /**
     * 校验 UserIds 工具仅对 null 与非正数ID返回 true。
     */
    @Test
    public void hasInvalidShouldDetectNullOrNonPositive() {
        // null 集合与空集合均视为无非法元素
        Assertions.assertFalse(UserIds.hasInvalid(null));
        Assertions.assertFalse(UserIds.hasInvalid(Collections.emptySet()));
        Assertions.assertFalse(UserIds.hasInvalid(Set.of(10000009L)));
        // 含 null、0、负数均视为非法
        Assertions.assertTrue(UserIds.hasInvalid(new HashSet<>(Arrays.asList((Long) null))));
        Assertions.assertTrue(UserIds.hasInvalid(Set.of(0L)));
        Assertions.assertTrue(UserIds.hasInvalid(Set.of(-1L)));
    }

    /**
     * InfoController 各批量查询接口遇到非法ID时返回业务错误，而非 500。
     *
     * @param userIds 非法用户ID集合
     * @throws Exception 反射注入失败
     */
    @ParameterizedTest
    @MethodSource("invalidUserIds")
    public void infoControllerShouldRejectInvalidUserIds(Set<Long> userIds) throws Exception {
        // 不注入任何下游依赖：若非法ID未被拦截，将触发 NullPointerException 或下游异常
        InfoController controller = newController(InfoController.class);
        // 逐个调用用户主页依赖的接口，断言统一返回业务错误码
        assertError(controller.userIdToUserMainInfo(userIds));
        assertError(controller.userIdToTagName(userIds));
        assertError(controller.userIdToUserIntroduceInfo(userIds));
        assertError(controller.userIdToPersonIntroduce(userIds));
        assertError(controller.userIdToUserInfo(userIds));
        assertError(controller.destUserIdToThumb(userIds, 10000010L));
        assertError(controller.destUserIdToFocus(userIds, 10000010L));
    }

    /**
     * InfoController 各批量查询接口传入空集合时返回成功与空结果。
     *
     * @throws Exception 反射注入失败
     */
    @Test
    public void infoControllerShouldReturnEmptyMapForEmptyIds() throws Exception {
        // 不注入任何下游依赖，空集合应直接短路返回
        InfoController controller = newController(InfoController.class);
        Set<Long> empty = Collections.emptySet();
        // 逐个断言返回成功且结果为空
        assertEmpty(controller.userIdToUserMainInfo(empty));
        assertEmpty(controller.userIdToTagName(empty));
        assertEmpty(controller.userIdToUserIntroduceInfo(empty));
        assertEmpty(controller.userIdToPersonIntroduce(empty));
        assertEmpty(controller.userIdToUserInfo(empty));
        assertEmpty(controller.destUserIdToThumb(empty, 10000010L));
        assertEmpty(controller.destUserIdToFocus(empty, 10000010L));
    }

    /**
     * 合法且不存在的用户ID应正常透传查询，返回空 Map 供前端展示「用户不存在」。
     *
     * @throws Exception 反射注入失败
     */
    @Test
    public void infoControllerShouldDelegateValidIdsAndReturnEmptyForUnknownUser() throws Exception {
        // 构造返回空结果的 InfoService 桩，模拟用户不存在
        InfoController controller = newController(InfoController.class);
        inject(controller, "infoService", new StubInfoService());
        // 查询不存在的用户ID
        R<Map<Long, UserIntroduceInfo>> result = controller.userIdToUserIntroduceInfo(Set.of(99999999L));
        // 断言正常透传且不抛 500，结果为空 Map
        Assertions.assertEquals(result.getCode(), StatusCode.SUCCESS.getCode());
        Assertions.assertNotNull(result.getData());
        Assertions.assertTrue(result.getData().isEmpty());
    }

    /**
     * ArticleController 遇到非法ID返回业务错误，空集合返回空结果。
     */
    @Test
    public void articleControllerShouldRejectInvalidUserIds() throws Exception {
        // 不注入下游依赖，非法ID应被前置拦截
        ArticleController controller = newController(ArticleController.class);
        // 含 null 的集合应返回业务错误而非 500
        assertError(controller.userIdToPrimaryPhotoId(new HashSet<>(Arrays.asList((Long) null))));
        assertError(controller.userIdToIntroduceTypeAndPhotoUrl(Set.of(0L)));
        // 空集合应返回空结果
        assertEmpty(controller.userIdToPrimaryPhotoId(Collections.emptySet()));
        assertEmpty(controller.userIdToIntroduceTypeAndPhotoUrl(Collections.emptySet()));
    }

    /**
     * check-self 对 null/非正数 pageUserId 返回业务错误，合法ID正常比较。
     */
    @Test
    public void checkSelfShouldRejectInvalidPageUserId() throws Exception {
        // 构造控制器（checkSelf 不依赖注入字段）
        SelfInfoController controller = newController(SelfInfoController.class);
        // 非法ID返回用户不存在业务错误
        R<Boolean> nullResult = controller.checkSelf(null, 10000010L);
        Assertions.assertEquals(nullResult.getCode(), StatusCode.ERROR.getCode());
        Assertions.assertEquals(nullResult.getMsg(), "用户不存在");
        R<Boolean> zeroResult = controller.checkSelf(0L, 10000010L);
        Assertions.assertEquals(zeroResult.getCode(), StatusCode.ERROR.getCode());
        // 合法ID仍按相等比较返回
        R<Boolean> selfResult = controller.checkSelf(10000010L, 10000010L);
        Assertions.assertEquals(selfResult.getCode(), StatusCode.SUCCESS.getCode());
        Assertions.assertTrue(selfResult.getData());
        R<Boolean> otherResult = controller.checkSelf(10000009L, 10000010L);
        Assertions.assertEquals(otherResult.getCode(), StatusCode.SUCCESS.getCode());
        Assertions.assertFalse(otherResult.getData());
    }

    /**
     * 断言响应为业务错误码。
     *
     * @param result 待断言响应
     */
    private static void assertError(R<?> result) {
        // 非法ID应返回 code=0 且提示用户ID不能为空
        Assertions.assertEquals(result.getCode(), StatusCode.ERROR.getCode());
        Assertions.assertEquals(result.getMsg(), "用户ID不能为空");
        Assertions.assertNull(result.getData());
    }

    /**
     * 断言响应为成功且结果为空 Map。
     *
     * @param result 待断言响应
     */
    private static void assertEmpty(R<? extends Map<Long, ?>> result) {
        // 空集合应返回成功且空 Map
        Assertions.assertEquals(result.getCode(), StatusCode.SUCCESS.getCode());
        Assertions.assertNotNull(result.getData());
        Assertions.assertTrue(result.getData().isEmpty());
    }

    /**
     * 通过反射以全 null 参数构造控制器，便于隔离测试前置参数校验。
     *
     * @param clazz 控制器类型
     * @param <T>   控制器泛型
     * @return 控制器实例
     * @throws Exception 反射失败
     */
    private static <T> T newController(Class<T> clazz) throws Exception {
        // 取第一个构造器（由 Lombok 生成或显式声明）
        @SuppressWarnings("unchecked")
        Constructor<T> constructor = (Constructor<T>) clazz.getDeclaredConstructors()[0];
        constructor.setAccessible(true);
        // 所有依赖传入 null：前置校验命中时不会访问任何依赖
        return constructor.newInstance(new Object[constructor.getParameterCount()]);
    }

    /**
     * 通过反射为 @Resource 字段注入桩依赖。
     *
     * @param target 目标控制器
     * @param name   字段名
     * @param value  桩对象
     * @throws Exception 反射失败
     */
    private static void inject(Object target, String name, Object value) throws Exception {
        // 定位私有字段并允许访问
        Field field = target.getClass().getDeclaredField(name);
        field.setAccessible(true);
        // 注入桩实现
        field.set(target, value);
    }

    /**
     * InfoService 桩：所有查询返回空 Map，用于验证合法ID透传。
     */
    private static class StubInfoService implements InfoService {
        @Override
        public Map<Long, UserInfo> userIdToUserInfo(Set<Long> userIds) {
            // 模拟用户不存在
            return Map.of();
        }

        @Override
        public Map<Long, String> userIdToUserName(Set<Long> userIds) {
            // 模拟用户不存在
            return Map.of();
        }

        @Override
        public Map<Long, Integer> userIdToProfilePhotoId(Set<Long> userIds) {
            // 模拟用户不存在
            return Map.of();
        }

        @Override
        public Map<Long, UserIntroduceInfo> userIdToUserIntroduceInfo(Set<Long> userIds) {
            // 模拟用户不存在
            return Map.of();
        }

        @Override
        public Map<Long, BasicInfo> userIdToBasicInfo(Set<Long> userIds) {
            // 模拟用户不存在
            return Map.of();
        }

        @Override
        public Map<Long, List<PersonIntroduce>> userIdToPersonIntroduce(Set<Long> userIds) {
            // 模拟用户不存在
            return Map.of();
        }

        @Override
        public Map<Integer, PersonIntroduce> introduceTypeIndexToPersonIntroduce(Set<Integer> introduceTypeIndexes, Long userId) {
            // 当前用例不涉及介绍类型查询
            return Map.of();
        }

        @Override
        public Map<Long, UserChatInfo> userIdToUserChatInfo(Set<Long> userIds, Long selfUserId) {
            // 当前用例不涉及聊天信息查询
            return Map.of();
        }
    }
}
