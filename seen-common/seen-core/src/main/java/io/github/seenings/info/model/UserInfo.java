package io.github.seenings.info.model;

import io.github.seenings.info.enumeration.Sex;

/**
 * 用户信息
 *
 * @param userId      用户ID
 * @param aliasName   用户昵称
 * @param sex         1男2女
 * @param mainPhotoId 头像照片ID
 * @param timeZone    用户时区偏好（IANA 时区名，如 Asia/Shanghai；null 表示跟随设备时区）
 */
public record UserInfo(Long userId, String aliasName, Sex sex, Integer mainPhotoId, String timeZone) {
}
