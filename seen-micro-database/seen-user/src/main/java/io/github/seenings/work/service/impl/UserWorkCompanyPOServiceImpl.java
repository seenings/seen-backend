package io.github.seenings.work.service.impl;

import cn.hutool.core.collection.ListUtil;
import io.github.seenings.core.util.CollUtil;
import io.github.seenings.work.po.UserWorkCompanyPO;
import io.github.seenings.work.service.UserWorkCompanyService;
import lombok.AllArgsConstructor;
import org.jooq.DSLContext;
import org.jooq.Field;
import org.jooq.Record;
import org.jooq.Table;
import org.jooq.impl.SQLDataType;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import static org.jooq.impl.DSL.field;
import static org.jooq.impl.DSL.table;

/**
 * UserWorkCompanyPOServiceImpl
 *
 * @author chixuehui
 * @since 2022-12-03
 */
@Service
@AllArgsConstructor
public class UserWorkCompanyPOServiceImpl implements UserWorkCompanyService {
    /**
     * 数据表元数据
     */
    public static class Meta {
        public static final Table<Record> TABLE_NAME = table("user_work_company");
        public static final Field<Integer> ID = field("id", SQLDataType.INTEGER.generatedByDefaultAsIdentity());
        public static final Field<Long> USER_ID = field("user_id", Long.class);
        public static final Field<String> COMPANY_NAME = field("company_name", String.class);
        public static final Field<LocalDateTime> UPDATE_TIME = field("update_time", LocalDateTime.class);
    }

    /**
     * 数据库操作上下文
     */
    private DSLContext dslContext;

    @Override
    public Map<Long, String> userIdToCompanyName(Set<Long> userIds) {
        List<Long> list = CollUtil.valueIsNullToList(userIds);
        if (cn.hutool.core.collection.CollUtil.isEmpty(list)) {
            return Collections.emptyMap();
        }
        return ListUtil.partition(list, 500).stream()
                .flatMap(subs -> dslContext.select(Meta.USER_ID, Meta.COMPANY_NAME)
                        .from(Meta.TABLE_NAME)
                        .where(Meta.USER_ID.in(subs))
                        .fetchInto(UserWorkCompanyPO.class).stream())
                .collect(Collectors.toMap(UserWorkCompanyPO::getUserId, UserWorkCompanyPO::getCompanyName, (o1, o2) -> o2));
    }

    @Override
    public boolean set(Long userId, String companyName) {
        String exists = userIdToCompanyName(Collections.singleton(userId)).get(userId);
        if (exists == null) {
            return dslContext.insertInto(Meta.TABLE_NAME)
                    .set(Meta.USER_ID, userId)
                    .set(Meta.COMPANY_NAME, companyName)
                    .set(Meta.UPDATE_TIME, LocalDateTime.now())
                    .execute() > 0;
        } else {
            return dslContext.update(Meta.TABLE_NAME)
                    .set(Meta.COMPANY_NAME, companyName)
                    .set(Meta.UPDATE_TIME, LocalDateTime.now())
                    .where(Meta.USER_ID.eq(userId))
                    .execute() > 0;
        }
    }
}
