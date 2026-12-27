package io.github.seenings.info.controller;

import io.github.seenings.info.http.UserController;
import io.github.seenings.info.service.UserService;
import lombok.AllArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.Map;
import java.util.Set;

/**
 * 用户信息
 */
@RestController
@AllArgsConstructor
public class UserControllerImpl implements UserController {
    /**
     * 用户信息
     */
    private UserService userService;

    @Override
    public Map<Long, String> userIdToPhoneNumber(Set<Long> userIds) {
        return userService.userIdToPhoneNumber(userIds);
    }

    @Override
    public Map<String, Long> phoneNumberToUserId(Set<String> phoneNumbers) {
        return userService.phoneNumberToUserId(phoneNumbers);
    }

    @Override
    public Long set(String phoneNumber) {
        return userService.set(phoneNumber);
    }

    @Override
    public Map<String, Long> emailToUserId(Set<String> emails) {
        // 委托服务层按邮箱批量查询用户ID
        return userService.emailToUserId(emails);
    }

    @Override
    public Long setByEmail(String email) {
        // 委托服务层按邮箱创建或获取用户ID
        return userService.setByEmail(email);
    }

    @Override
    public Map<Long, String> userIdToTimeZone(Set<Long> userIds) {
        return userService.userIdToTimeZone(userIds);
    }

    @Override
    public boolean setTimeZone(Long userId, String timeZone) {
        return userService.setTimeZone(userId, timeZone);
    }
}
