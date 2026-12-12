package io.github.seenings.login.service.impl;

import io.github.seenings.login.entity.SmsCode;
import io.github.seenings.login.service.ISmsCodeService;
import io.github.seenings.sys.service.SysService;
import lombok.AllArgsConstructor;
import org.jooq.DSLContext;
import org.jooq.Field;
import org.jooq.Record;
import org.jooq.impl.SQLDataType;
import org.jooq.Table;
import org.jooq.impl.DSL;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;

/**
 * <p>
 * 短信验证码列表 服务实现类
 * </p>
 *
 * @author chixh
 * @since 2021-05-08
 */
@AllArgsConstructor
@Repository
public class SmsCodeServiceImpl implements ISmsCodeService {

    /**
     * 短信验证码表元数据。
     */
    public static class Meta {
        public static final Table<Record> TABLE_NAME = DSL.table("sms_code");
        public static final Field<Integer> ID = DSL.field("id", SQLDataType.INTEGER.generatedByDefaultAsIdentity());
        public static final Field<String> PHONE = DSL.field("phone", String.class);
        public static final Field<Integer> SMS_ID = DSL.field("sms_id", Integer.class);
        public static final Field<Integer> SMS_CODE = DSL.field("sms_code", Integer.class);
        public static final Field<LocalDateTime> UPDATE_TIME = DSL.field("update_time", LocalDateTime.class);
    }

    private final DSLContext dslContext;

    private final SysService sysService;

    @Override
    public boolean validate(String phone, Integer smsId, Integer smsCode) {

        if (!sysService.isProd()) {
            return true;
        }
        int count = dslContext.fetchCount(Meta.TABLE_NAME,
                Meta.PHONE.eq(phone),
                Meta.SMS_ID.eq(smsId),
                Meta.SMS_CODE.eq(smsCode));
        return count == 1;
    }
}
