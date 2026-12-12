package io.github.seenings.login.service.impl;

import java.time.LocalDateTime;

import lombok.AllArgsConstructor;
import org.jooq.DSLContext;
import org.springframework.stereotype.Service;

import io.github.seenings.login.service.SendSmsService;
import io.github.seenings.sys.service.SysService;

import cn.hutool.core.util.RandomUtil;


@AllArgsConstructor
@Service
public class SendSmsServiceImpl implements SendSmsService {
    private final SysService sysService;

    private final DSLContext dslContext;

    @Override
    public void sendSmsCode(String phone, int smsCode) {
        // 调用第三方短信api服务向客户手机发送验证码
        // send TODO，抛出异常
    }

    @Override
    public int generateCode(String phone) {
        // 生成验证码id
        int smsId = RandomUtil.randomInt(100000, 999999);
        // 生成验证码code
        int smsCode;
        if (!sysService.isProd()) {
            smsCode = 123456;// TODO 等上线再随机生成，现在定为123456
        } else {
            smsCode = RandomUtil.randomInt(100000, 999999);
            // 调用第三方短信api服务向客户手机发送验证码
            sendSmsCode(phone, smsCode);
        }
        // 存入数据库
        dslContext.insertInto(SmsCodeServiceImpl.Meta.TABLE_NAME)
                .set(SmsCodeServiceImpl.Meta.PHONE, phone)
                .set(SmsCodeServiceImpl.Meta.SMS_CODE, smsCode)
                .set(SmsCodeServiceImpl.Meta.SMS_ID, smsId)
                .set(SmsCodeServiceImpl.Meta.UPDATE_TIME, LocalDateTime.now())
                .execute();
        return smsId;
    }
}
