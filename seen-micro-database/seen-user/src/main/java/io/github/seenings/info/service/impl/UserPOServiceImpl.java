package io.github.seenings.info.service.impl;

import cn.hutool.core.collection.ListUtil;
import io.github.seenings.core.util.CollUtil;
import io.github.seenings.info.po.UserPO;
import io.github.seenings.info.service.UserService;
import io.github.seenings.time.util.SeenTimeUtils;
import lombok.AllArgsConstructor;
import org.jooq.DSLContext;
import org.jooq.Field;
import org.jooq.Record;
import org.jooq.Table;
import org.jooq.impl.SQLDataType;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import static org.jooq.impl.DSL.field;
import static org.jooq.impl.DSL.table;

/**
 * UserPOServiceImpl
 *
 * @author chixuehui
 * @since 2023-02-11
 */
@Service
@AllArgsConstructor
public class UserPOServiceImpl implements UserService {
    /**
     * 数据表元数据
     */
    public static class Meta {
        public static final Table<Record> TABLE_NAME = table("user");
        public static final Field<Long> ID = field("id", SQLDataType.BIGINT.generatedByDefaultAsIdentity());
        public static final Field<String> PHONE = field("phone", String.class);
        /**
         * 邮箱（邮箱验证码注册/登录账号）
         */
        public static final Field<String> EMAIL = field("email", String.class);
        public static final Field<LocalDateTime> UPDATE_TIME = field("update_time", LocalDateTime.class);
        /**
         * 用户时区偏好（IANA 时区名，NULL 表示跟随设备时区）
         */
        public static final Field<String> TIME_ZONE = field("time_zone", String.class);
    }

    /**
     * 数据库操作上下文
     */
    private DSLContext dslContext;

    @Override
    public Map<Long, String> userIdToPhoneNumber(Set<Long> userIds) {
        List<Long> list = CollUtil.valueIsNullToList(userIds);
        if (cn.hutool.core.collection.CollUtil.isEmpty(list)) {
            return Collections.emptyMap();
        }
        return ListUtil.partition(list, 500).stream()
                .flatMap(subs -> dslContext.select(Meta.ID, Meta.PHONE)
                        .from(Meta.TABLE_NAME)
                        .where(Meta.ID.in(subs))
                        .fetchInto(UserPO.class).stream())
                // 邮箱注册用户手机号为空，跳过以避免 Collectors.toMap 对 null 值抛 NPE
                .filter(user -> user.getPhone() != null)
                .collect(Collectors.toMap(UserPO::getId, UserPO::getPhone));
    }

    @Override
    public Map<String, Long> phoneNumberToUserId(Set<String> phoneNumbers) {
        List<String> list = CollUtil.valueIsNullToList(phoneNumbers);
        if (cn.hutool.core.collection.CollUtil.isEmpty(list)) {
            return Collections.emptyMap();
        }
        return ListUtil.partition(list, 500).stream()
                .flatMap(subs -> dslContext.select(Meta.ID, Meta.PHONE)
                        .from(Meta.TABLE_NAME)
                        .where(Meta.PHONE.in(subs))
                        .fetchInto(UserPO.class).stream())
                .collect(Collectors.toMap(UserPO::getPhone, UserPO::getId));
    }

    @Override
    public Long set(String phoneNumber) {
        Long userId = phoneNumberToUserId(Collections.singleton(phoneNumber)).get(phoneNumber);
        if (userId == null) {
            Long id = dslContext.insertInto(Meta.TABLE_NAME)
                    .set(Meta.PHONE, phoneNumber)
                    .set(Meta.UPDATE_TIME, SeenTimeUtils.nowUtc())
                    .returningResult(Meta.ID)
                    .fetchOptional().map(r -> r.get(Meta.ID)).orElse(null);
            return id;
        } else {
            // 已存在该电话号码
            return userId;
        }
    }

    @Override
    public Map<String, Long> emailToUserId(Set<String> emails) {
        // 空入参直接返回空 Map，避免无意义查询
        List<String> list = CollUtil.valueIsNullToList(emails);
        if (cn.hutool.core.collection.CollUtil.isEmpty(list)) {
            return Collections.emptyMap();
        }
        // 分批查询邮箱对应用户ID，避免 IN 列表过长
        return ListUtil.partition(list, 500).stream()
                .flatMap(subs -> dslContext.select(Meta.ID, Meta.EMAIL)
                        .from(Meta.TABLE_NAME)
                        .where(Meta.EMAIL.in(subs))
                        .fetchInto(UserPO.class).stream())
                // 仅保留邮箱非空记录并构建邮箱到用户ID的映射
                .filter(user -> user.getEmail() != null)
                .collect(Collectors.toMap(UserPO::getEmail, UserPO::getId));
    }

    @Override
    public Long setByEmail(String email) {
        // 邮箱统一小写去空白，保证同一邮箱命中同一账号
        String normalizedEmail = email == null ? "" : email.trim().toLowerCase(Locale.ROOT);
        // 先查询邮箱是否已注册
        Long userId = emailToUserId(Collections.singleton(normalizedEmail)).get(normalizedEmail);
        if (userId != null) {
            // 已存在该邮箱：直接返回原用户ID
            return userId;
        }
        // 邮箱不存在：创建仅带邮箱的用户（手机号为空），由数据库返回自增用户ID
        return dslContext.insertInto(Meta.TABLE_NAME)
                .set(Meta.EMAIL, normalizedEmail)
                .set(Meta.UPDATE_TIME, SeenTimeUtils.nowUtc())
                .returningResult(Meta.ID)
                .fetchOptional().map(r -> r.get(Meta.ID)).orElse(null);
    }

    @Override
    public Map<Long, String> userIdToTimeZone(Set<Long> userIds) {
        List<Long> list = CollUtil.valueIsNullToList(userIds);
        if (cn.hutool.core.collection.CollUtil.isEmpty(list)) {
            return Collections.emptyMap();
        }
        // 未设置时区的用户在 Map 中不出现，由调用方按「跟随设备」处理
        Map<Long, String> result = new HashMap<>();
        ListUtil.partition(list, 500).forEach(subs ->
                dslContext.select(Meta.ID, Meta.TIME_ZONE)
                        .from(Meta.TABLE_NAME)
                        .where(Meta.ID.in(subs))
                        .fetch()
                        .forEach(record -> {
                            String timeZone = record.get(Meta.TIME_ZONE);
                            if (timeZone != null && !timeZone.isBlank()) {
                                result.put(record.get(Meta.ID), timeZone);
                            }
                        }));
        return result;
    }

    @Override
    public boolean setTimeZone(Long userId, String timeZone) {
        // 非法用户ID或非 IANA 时区直接拒绝，避免脏数据进入用户表
        if (userId == null || !SeenTimeUtils.isValidTimeZoneOrBlank(timeZone)) {
            return false;
        }
        // 空白统一存 NULL，表示跟随设备时区
        String normalized = (timeZone == null || timeZone.isBlank()) ? null : timeZone.trim();
        return dslContext.update(Meta.TABLE_NAME)
                .set(Meta.TIME_ZONE, normalized)
                .set(Meta.UPDATE_TIME, SeenTimeUtils.nowUtc())
                .where(Meta.ID.eq(userId))
                .execute() > 0;
    }
}
