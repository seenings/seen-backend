package io.github.seenings.address.admindivision;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * 行政区划代码工具单测：官方补零码归一化与格式校验。
 *
 * @author 池老师
 * @since 2027-01-01
 */
public class AdminDivisionCodeUtilTest {

    @Test
    public void shouldNormalizePaddedProvinceCode() {
        // 省级 9 位补零 → 6 位法定码
        Assertions.assertEquals("110000", AdminDivisionCodeUtil.normalize("110000000", 1));
        // 地级 9 位补零 → 6 位法定码
        Assertions.assertEquals("130100", AdminDivisionCodeUtil.normalize("130100000", 2));
        // 县级 9 位补零 → 6 位法定码
        Assertions.assertEquals("110101", AdminDivisionCodeUtil.normalize("110101000", 3));
        // 12 位补零同样支持
        Assertions.assertEquals("110101", AdminDivisionCodeUtil.normalize("110101000000", 3));
    }

    @Test
    public void shouldKeepNineDigitTownshipCode() {
        // 乡级 9 位有效码结尾非 0，保持不变
        Assertions.assertEquals("110101001", AdminDivisionCodeUtil.normalize("110101001", 4));
        // 12 位补零的乡级同样取前 9 位
        Assertions.assertEquals("110101001", AdminDivisionCodeUtil.normalize("110101001000", 4));
    }

    @Test
    public void shouldRejectInvalidNormalizeInput() {
        // 乡级代码被误标县级时，剩余位非 0 应拒绝
        Assertions.assertNull(AdminDivisionCodeUtil.normalize("110101001", 3));
        // 非数字输入拒绝
        Assertions.assertNull(AdminDivisionCodeUtil.normalize("110abc000", 1));
        // 空输入拒绝
        Assertions.assertNull(AdminDivisionCodeUtil.normalize(null, 1));
        Assertions.assertNull(AdminDivisionCodeUtil.normalize("", 1));
    }

    @Test
    public void shouldValidateProvinceCode() {
        // 合法省码：6 位且后 4 位为 0
        Assertions.assertTrue(AdminDivisionCodeUtil.isValidProvinceCode("110000"));
        // 县码不是省码
        Assertions.assertFalse(AdminDivisionCodeUtil.isValidProvinceCode("110101"));
        Assertions.assertFalse(AdminDivisionCodeUtil.isValidProvinceCode(null));
    }

    @Test
    public void shouldDerivePrefectureAndPaddedParent() {
        // 县码 → 地级兜底码
        Assertions.assertEquals("110100", AdminDivisionCodeUtil.prefectureOf("110101"));
        // 地级码本身 → 自身
        Assertions.assertEquals("110100", AdminDivisionCodeUtil.prefectureOf("110100"));
        // 6 位码补零到 12 位，用于接口 parentCode
        Assertions.assertEquals("110101000000", AdminDivisionCodeUtil.toPaddedParent("110101"));
        // 空码 → 空串（查询省级）
        Assertions.assertEquals("", AdminDivisionCodeUtil.toPaddedParent(null));
    }
}
