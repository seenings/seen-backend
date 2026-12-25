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
