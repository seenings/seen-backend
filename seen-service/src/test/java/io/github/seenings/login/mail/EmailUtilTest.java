package io.github.seenings.login.mail;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/**
 * 邮箱归一化与格式校验工具单元测试。
 *
 * @author 池老师
 */
public class EmailUtilTest {

    /**
     * 归一化：去首尾空白并转小写，空值返回空字符串。
     */
    @Test
    public void shouldNormalizeEmail() {
        assertEquals("user@example.com", EmailUtil.normalize("  User@Example.COM "));
        assertEquals("", EmailUtil.normalize(null));
        assertEquals("", EmailUtil.normalize("   "));
    }

    /**
     * 合法性：常见邮箱通过，缺失域名/后缀、非法字符与超长邮箱拒绝。
     */
    @Test
    public void shouldValidateEmail() {
        assertTrue(EmailUtil.isValid("user@example.com"));
        assertTrue(EmailUtil.isValid(" User.Name+tag@Sub.Example.CN "));
        assertFalse(EmailUtil.isValid(null));
        assertFalse(EmailUtil.isValid(""));
        assertFalse(EmailUtil.isValid("not-an-email"));
        assertFalse(EmailUtil.isValid("user@example"));
        assertFalse(EmailUtil.isValid("user name@example.com"));
        // 超过 128 字符的邮箱拒绝，避免超出数据库列长度
        String longEmail = "a".repeat(120) + "@example.com";
        assertFalse(EmailUtil.isValid(longEmail));
    }
}
