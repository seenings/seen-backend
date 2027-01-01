package io.github.seenings.common.model;

import java.time.LocalDate;

/**
 * 行政区划当前生效版本信息
 *
 * @author 池老师
 * @since 2027-01-01
 * @param versionCode 版本标识，如 XZQH-2026-12-31
 * @param sourceTable 民政部发布表名，如 Xzqh20251231
 * @param dataCutoff  数据截止日期（官方发布的截止时点）
 */
public record AdminDivisionVersionInfo(String versionCode, String sourceTable, LocalDate dataCutoff) {}
