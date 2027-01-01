package io.github.seenings.info.model;

import java.time.LocalDate;
import java.util.List;

/**
 * BasicInformation
 *
 * @author chixuehui
 * @since 2023-02-11
 * @param aliasName 别名
 * @param birthDate 出生年月日
 * @param sex   性别
 * @param stature   身高
 * @param weight    体重
 * @param currentResidence  现居地（旧版省/市自增 ID 字符串，兼容展示）
 * @param birthPlace    出生地（旧版省/市自增 ID 字符串，兼容展示）
 * @param maritalStatus 婚姻状况
 * @param currentResidenceCodes 现居住地新版行政区划代码 [省码, 地/县码]；旧数据为 null，前端据此提示用户确认更新
 * @param birthPlaceCodes       出生地新版行政区划代码 [省码, 地/县码]；旧数据为 null
 */
public record BasicInformation(
        String aliasName,
        LocalDate birthDate,
        Integer sex,
        Integer stature,
        Integer weight,
        List<String> currentResidence,
        List<String> birthPlace,
        Integer maritalStatus,
        List<String> currentResidenceCodes,
        List<String> birthPlaceCodes) {}
