package io.github.seenings.info.service;

import java.util.Map;
import java.util.Set;

/**
 * UserService
 *
 * @author chixuehui
 * @since 2023-02-11
 */
public interface UserService {
    Map<Long, String> userIdToPhoneNumber(Set<Long> userIds);

    Map<String, Long> phoneNumberToUserId(Set<String> phoneNumbers);

    Long set(String phoneNumber);

    /**
     * 按邮箱批量查询用户ID（邮箱不区分大小写，调用方需传入归一化小写邮箱）。
     *
     * @param emails 邮箱集合
     * @return 邮箱对应用户ID
     */
    Map<String, Long> emailToUserId(Set<String> emails);

    /**
     * 按邮箱创建或获取用户ID：邮箱不存在时创建仅带邮箱的用户，已存在则返回原用户ID。
     *
     * @param email 邮箱
     * @return 用户ID
     */
    Long setByEmail(String email);

    /**
     * 查询用户时区偏好（IANA 时区名，未设置的用户不在返回 Map 中）。
     *
     * @param userIds 用户ID集合
     * @return 用户ID对应用户时区
     */
    Map<Long, String> userIdToTimeZone(Set<Long> userIds);

    /**
     * 保存用户时区偏好；传空表示恢复为跟随设备时区。
     *
     * @param userId   用户ID
     * @param timeZone IANA 时区名，允许 null / 空字符串
     * @return 是否保存成功（时区非法或用户不存在时返回 false）
     */
    boolean setTimeZone(Long userId, String timeZone);
}
