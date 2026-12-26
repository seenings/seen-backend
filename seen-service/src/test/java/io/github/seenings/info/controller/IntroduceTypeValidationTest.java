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
 * 个人介绍类型索引查询接口的参数校验单元测试。
 * 覆盖 null 元素、未定义索引、空集合与合法索引透传场景。
 *
 * @author 池老师
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
public class IntroduceTypeValidationTest {

    /**
     * 提供包含 null 元素的非法介绍类型集合，模拟前端 NaN 序列化后的 [null]。
     *
     * @return 非法介绍类型集合
     */
    static Stream<Arguments> nullElementIndexes() {
        // 完全由 null 组成的集合
        Set<Integer> onlyNull = new HashSet<>(Collections.singletonList((Integer) null));
        // 合法值与 null 混合的集合
        Set<Integer> mixed = new HashSet<>(Arrays.asList(0, null));
        return Stream.of(
                Arguments.of(onlyNull),
                Arguments.of(mixed)
        );
    }

    /**
     * 提供未在 IntroduceTypeEnum 中定义的非法索引。
     *
     * @return 非法索引集合
     */
    static Stream<Arguments> unknownIndexes() {
        return Stream.of(
                Arguments.of(Set.of(7)),
                Arguments.of(Set.of(-1)),
                Arguments.of(Set.of(0, 99))
        );
    }

    /**
     * 集合含 null 元素时应返回业务错误「介绍类型不能为空」，不访问下游服务。
     *
     * @param indexes 含 null 的集合
     * @throws Exception 反射构造控制器失败
     */
    @ParameterizedTest
    @MethodSource("nullElementIndexes")
    public void shouldReturnEmptyErrorWhenIndexesContainNull(Set<Integer> indexes) throws Exception {
        // 不注入下游依赖：若未拦截 null，将触发空指针或下游 500
        InfoController controller = newController(InfoController.class);
        // 调用被测接口
        R<Map<Integer, PersonIntroduce>> result = controller.introduceTypeIndexToPersonIntroduce(indexes, 10000010L);
        // 断言返回业务错误码与明确提示
        Assertions.assertEquals(result.getCode(), StatusCode.ERROR.getCode());
        Assertions.assertEquals(result.getMsg(), "介绍类型不能为空");
        Assertions.assertNull(result.getData());
    }

    /**
     * 请求体为 null 时应返回业务错误而非抛出空指针。
     *
     * @throws Exception 反射构造控制器失败
     */
    @Test
    public void shouldReturnEmptyErrorWhenRequestBodyIsNull() throws Exception {
        // 不注入下游依赖，验证前置判空
        InfoController controller = newController(InfoController.class);
        // 直接传入 null 请求体
        R<Map<Integer, PersonIntroduce>> result = controller.introduceTypeIndexToPersonIntroduce(null, 10000010L);
        // 断言返回业务错误
        Assertions.assertEquals(result.getCode(), StatusCode.ERROR.getCode());
        Assertions.assertEquals(result.getMsg(), "介绍类型不能为空");
    }

    /**
     * 集合含未定义索引时应返回业务错误「介绍类型不合法」。
     *
     * @param indexes 未定义索引集合
     * @throws Exception 反射构造控制器失败
     */
    @ParameterizedTest
    @MethodSource("unknownIndexes")
    public void shouldReturnErrorWhenIndexesAreUnknown(Set<Integer> indexes) throws Exception {
        // 不注入下游依赖：非法索引应在进下游前被拦截
        InfoController controller = newController(InfoController.class);
        // 调用被测接口
        R<Map<Integer, PersonIntroduce>> result = controller.introduceTypeIndexToPersonIntroduce(indexes, 10000010L);
        // 断言返回业务错误与提示
        Assertions.assertEquals(result.getCode(), StatusCode.ERROR.getCode());
        Assertions.assertEquals(result.getMsg(), "介绍类型不合法");
        Assertions.assertNull(result.getData());
    }

    /**
     * 空集合应直接返回成功与空结果，不访问下游服务。
     *
     * @throws Exception 反射构造控制器失败
     */
    @Test
    public void shouldReturnEmptyMapWhenIndexesAreEmpty() throws Exception {
        // 不注入下游依赖，空集合应短路返回
        InfoController controller = newController(InfoController.class);
        // 调用空集合
        R<Map<Integer, PersonIntroduce>> result = controller.introduceTypeIndexToPersonIntroduce(Collections.emptySet(), 10000010L);
        // 断言成功且数据为空
        Assertions.assertEquals(result.getCode(), StatusCode.SUCCESS.getCode());
        Assertions.assertNotNull(result.getData());
        Assertions.assertTrue(result.getData().isEmpty());
    }

    /**
     * 合法索引应透传到 InfoService 并原样返回结果。
     *
     * @throws Exception 反射注入失败
     */
    @Test
    public void shouldDelegateValidIndexesToService() throws Exception {
        // 构造控制器并注入桩服务
        InfoController controller = newController(InfoController.class);
        // 桩服务记录收到的索引集合并返回固定数据
        RecordingInfoService stub = new RecordingInfoService();
        inject(controller, "infoService", stub);
        // 传入多个合法介绍类型索引（主页、个人简介、对未来的向往）
        Set<Integer> indexes = Set.of(0, 1, 6);
        // 调用被测接口
        R<Map<Integer, PersonIntroduce>> result = controller.introduceTypeIndexToPersonIntroduce(indexes, 10000010L);
        // 断言成功并透传了相同的索引集合
        Assertions.assertEquals(result.getCode(), StatusCode.SUCCESS.getCode());
        Assertions.assertEquals(stub.receivedIndexes, indexes);
        // 断言返回桩服务构造的介绍数据
        Assertions.assertNotNull(result.getData());
        Assertions.assertEquals(result.getData().size(), 1);
        Assertions.assertEquals(result.getData().get(0).introduceTitle(), "主页");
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
        // 取第一个构造器并允许访问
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
     * InfoService 桩：记录查询入参并返回固定介绍数据。
     */
    private static class RecordingInfoService implements InfoService {

        /** 记录最近一次收到的介绍类型索引集合 */
        private Set<Integer> receivedIndexes;

        @Override
        public Map<Long, UserInfo> userIdToUserInfo(Set<Long> userIds) {
            // 当前用例不涉及
            return Map.of();
        }

        @Override
        public Map<Long, String> userIdToUserName(Set<Long> userIds) {
            // 当前用例不涉及
            return Map.of();
        }

        @Override
        public Map<Long, Integer> userIdToProfilePhotoId(Set<Long> userIds) {
            // 当前用例不涉及
            return Map.of();
        }

        @Override
        public Map<Long, UserIntroduceInfo> userIdToUserIntroduceInfo(Set<Long> userIds) {
            // 当前用例不涉及
            return Map.of();
        }

        @Override
        public Map<Long, BasicInfo> userIdToBasicInfo(Set<Long> userIds) {
            // 当前用例不涉及
            return Map.of();
        }

        @Override
        public Map<Long, List<PersonIntroduce>> userIdToPersonIntroduce(Set<Long> userIds) {
            // 当前用例不涉及
            return Map.of();
        }

        @Override
        public Map<Integer, PersonIntroduce> introduceTypeIndexToPersonIntroduce(Set<Integer> introduceTypeIndexes, Long userId) {
            // 记录入参，供测试断言透传结果
            this.receivedIndexes = introduceTypeIndexes;
            // 返回固定的一条介绍数据（索引 0 对应主页）
            return Map.of(0, new PersonIntroduce(0, "主页", "介绍内容", Map.of()));
        }

        @Override
        public Map<Long, UserChatInfo> userIdToUserChatInfo(Set<Long> userIds, Long selfUserId) {
            // 当前用例不涉及
            return Map.of();
        }
    }
}
