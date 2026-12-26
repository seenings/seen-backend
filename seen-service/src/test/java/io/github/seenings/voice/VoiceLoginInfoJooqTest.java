package io.github.seenings.voice;

import org.junit.jupiter.api.TestInstance;
import io.github.seenings.common.model.R;
import io.github.seenings.info.entity.Info;
import io.github.seenings.info.service.impl.InfoServiceImpl;
import io.github.seenings.login.service.impl.SendSmsServiceImpl;
import io.github.seenings.login.service.impl.SmsCodeServiceImpl;
import io.github.seenings.sys.service.SysService;
import io.github.seenings.voice.controller.VoiceController;
import io.github.seenings.voice.entity.Voice;
import io.github.seenings.voice.service.impl.VoiceServiceImpl;
import org.jooq.DSLContext;
import org.jooq.SQLDialect;
import org.jooq.impl.DSL;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.sql.Connection;
import java.sql.DriverManager;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 验证 seen-service 的 voice / login / info 持久化层切换到 jOOQ 后逻辑一致。
 *
 * @author 池老师
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
public class VoiceLoginInfoJooqTest {

    private Connection connection;
    private DSLContext dsl;
    private VoiceServiceImpl voiceService;
    private VoiceController voiceController;
    private SmsCodeServiceImpl smsCodeService;
    private SendSmsServiceImpl sendSmsService;
    private InfoServiceImpl infoService;

    /**
     * 生产环境桩：让短信校验走真实数据库分支
     */
    private final SysService prodSysService = new SysService() {
        @Override
        public boolean dev() {
            return false;
        }

        @Override
        public boolean isProd() {
            return true;
        }
    };

    @BeforeAll
    public void setUp() throws Exception {
        connection = DriverManager.getConnection(
                "jdbc:h2:mem:voicedb;DB_CLOSE_DELAY=-1;MODE=MySQL", "sa", "");
        dsl = DSL.using(connection, SQLDialect.H2);

        dsl.execute("create table voice (id int auto_increment primary key, file_id int, path varchar(400), "
                + "deleted tinyint default 0 not null, update_time timestamp default current_timestamp not null, "
                + "update_user int default 8888 not null)");
        dsl.execute("create table file (id int auto_increment primary key, storage_type int not null, "
                + "path varchar(2000) not null, name varchar(2000) not null)");
        dsl.execute("create table sms_code (id int auto_increment primary key, phone varchar(20) not null, "
                + "sms_id int not null, sms_code int not null, "
                + "update_time timestamp default current_timestamp not null, update_user int default 8888 not null)");
        dsl.execute("create table user_info (id int auto_increment primary key, user_id bigint not null, "
                + "name varchar(30) not null, sex tinyint not null, profile_photo_id int not null, "
                + "create_time timestamp default current_timestamp, "
                + "update_time timestamp default current_timestamp not null, update_user int default 8888 not null)");

        voiceService = new VoiceServiceImpl(dsl);
        // SeenConfig / NowComponent 仅在 upload 接口使用，CRUD 用例无需真实实例
        voiceController = new VoiceController(voiceService, dsl, null, null);
        smsCodeService = new SmsCodeServiceImpl(dsl, prodSysService);
        sendSmsService = new SendSmsServiceImpl(prodSysService, dsl);
        // InfoServiceImpl 构造参数较多，仅本用例涉及的 dslContext 需要真实值
        infoService = new InfoServiceImpl(dsl,
                null, null, null, null, null, null, null, null, null, null,
                null, null, null, null, null, null, null, null, null, null, null,
                null);
    }

    @AfterAll
    public void tearDown() throws Exception {
        if (connection != null) {
            connection.close();
        }
    }

    /**
     * 语音：写入返回自增主键（H2 默认方言路径）。
     */
    @Test
    public void testSetPathReturnsId() {
        Integer id = voiceService.setPath("/voice/a.mp3", 1L);
        assertNotNull(id, "setPath 必须返回自增主键");
        assertTrue(id > 0);

        assertEquals(voiceService.voiceIdToPath(Set.of(id)).get(id), "/voice/a.mp3");
    }

    /**
     * 语音：按 ID 批量取路径与 URL。
     */
    @Test
    public void testVoiceIdToPathAndUrl() {
        Integer id1 = voiceService.setPath("/voice/b.mp3", 1L);
        Integer id2 = voiceService.setPath("/voice/c.mp3", 1L);

        Map<Integer, String> paths = voiceService.voiceIdToPath(Set.of(id1, id2));
        assertEquals(paths.size(), 2);
        assertEquals(paths.get(id1), "/voice/b.mp3");
        assertEquals(paths.get(id2), "/voice/c.mp3");

        Map<Integer, String> urls = voiceService.voiceIdToUrl(Set.of(id1));
        assertNotNull(urls.get(id1));
        // 本地路径映射 URL 已移除，统一返回文件内容读取接口地址
        assertTrue(urls.get(id1).startsWith("/seen/rest-v1/file/file-content/voice-id-to-resources?voiceId="));
        assertTrue(urls.get(id1).endsWith(String.valueOf(id1)));
    }

    /**
     * 语音：空入参短路。
     */
    @Test
    public void testVoiceEmptyInput() {
        assertTrue(voiceService.voiceIdToPath(null).isEmpty());
        assertTrue(voiceService.voiceIdToPath(Set.of()).isEmpty());
    }

    /**
     * 语音：MySQL 方言下 insert 必须取回自增主键（依赖 identity 声明）。
     */
    @Test
    public void testSetPathReturnsIdUnderMySqlDialect() throws Exception {
        try (Connection mysqlConn = DriverManager.getConnection(
                "jdbc:h2:mem:voice_mysql;DB_CLOSE_DELAY=-1;MODE=MySQL", "sa", "")) {
            DSLContext mysqlDsl = DSL.using(mysqlConn, SQLDialect.MYSQL);
            mysqlDsl.execute("create table voice (id int auto_increment primary key, file_id int, path varchar(400), "
                    + "deleted tinyint default 0 not null, "
                    + "update_time timestamp default current_timestamp not null, "
                    + "update_user int default 8888 not null)");

            VoiceServiceImpl svc = new VoiceServiceImpl(mysqlDsl);
            Integer id = svc.setPath("/voice/mysql.mp3", 1L);
            assertNotNull(id, "MySQL 方言下 voice 自增主键不能为 null");
            assertEquals(id.intValue(), 1);
        }
    }

    /**
     * Controller 层：原来直接调用 Mapper，现改为 jOOQ，语义需保持一致
     * （put 仅更新非 null 字段）。
     */
    @Test
    public void testVoiceControllerCrud() {
        Voice create = new Voice();
        create.setPath("/voice/controller.mp3");
        R<Voice> created = voiceController.post(create);
        Integer id = created.getData().getId();
        assertNotNull(id, "post 必须回填自增主键");

        // 只带 path 更新，不应把 deleted 覆盖为 null
        Voice patch = new Voice();
        patch.setId(id);
        patch.setPath("/voice/controller2.mp3");
        voiceController.put(patch);

        Voice loaded = voiceController.get(id).getData();
        assertEquals(loaded.getPath(), "/voice/controller2.mp3");
        assertEquals(loaded.getDeleted(), Integer.valueOf(0), "未传的字段必须保持库中原值");

        // 逻辑删除
        voiceController.del(id);
        assertEquals(voiceController.get(id).getData().getDeleted(), Integer.valueOf(1), "删除应置 deleted=1");

        assertNull(voiceController.get(999999).getData());
    }

    /**
     * 语音：参考照片模式写入 file 表与 voice.file_id，并解析出 MINIO 存储信息。
     */
    @Test
    public void testVoiceFileStorageLikePhoto() {
        Integer fileId = voiceService.setFile(io.github.seenings.file.enumeration.StorageType.MINIO,
                "20261226-123456-0001-record.webm", "record.webm");
        assertNotNull(fileId, "file 记录必须返回自增主键");
        Integer voiceId = voiceService.setFileId(fileId, "20261226-123456-0001-record.webm");
        assertNotNull(voiceId, "voice 记录必须返回自增主键");

        Map<Integer, io.github.seenings.file.model.StorageTypeAndPath> map =
                voiceService.voiceIdToStorageTypeAndPath(Set.of(voiceId));
        assertNotNull(map.get(voiceId));
        assertEquals(io.github.seenings.file.enumeration.StorageType.MINIO, map.get(voiceId).storageType());
        assertEquals("20261226-123456-0001-record.webm", map.get(voiceId).path());
    }

    /**
     * 语音：历史本地 path 记录在无 file_id 时仍解析为 LOCAL 存储信息。
     */
    @Test
    public void testVoiceLegacyLocalPathFallback() {
        Integer id = voiceService.setPath("/legacy/a.webm", 1L);
        Map<Integer, io.github.seenings.file.model.StorageTypeAndPath> map =
                voiceService.voiceIdToStorageTypeAndPath(Set.of(id));
        assertEquals(io.github.seenings.file.enumeration.StorageType.LOCAL, map.get(id).storageType());
        assertEquals("/legacy/a.webm", map.get(id).path());
    }

    /**
     * 短信验证码：生产环境下必须命中唯一记录才通过。
     */
    @Test
    public void testSmsCodeValidate() {
        dsl.execute("insert into sms_code (phone, sms_id, sms_code) values (?, ?, ?)",
                "13800000000", 111111, 222222);

        assertTrue(smsCodeService.validate("13800000000", 111111, 222222));
        assertTrue(!smsCodeService.validate("13800000000", 111111, 999999), "验证码错误必须校验失败");
        assertTrue(!smsCodeService.validate("13900000000", 111111, 222222), "手机号不符必须校验失败");
    }

    /**
     * 短信验证码：非生产环境直接放行。
     */
    @Test
    public void testSmsCodeValidateSkipsInNonProd() {
        SysService devSys = new SysService() {
            @Override
            public boolean dev() {
                return true;
            }

            @Override
            public boolean isProd() {
                return false;
            }
        };
        SmsCodeServiceImpl devService = new SmsCodeServiceImpl(dsl, devSys);
        assertTrue(devService.validate("unknown", 1, 2));
    }

    /**
     * 生成验证码：必须落库并返回 smsId。
     * <p>非生产环境下验证码固定为 123456，因此用 dev 桩生成，再用 prod 桩校验。</p>
     */
    @Test
    public void testGenerateSmsCodePersists() {
        SysService devSys = new SysService() {
            @Override
            public boolean dev() {
                return true;
            }

            @Override
            public boolean isProd() {
                return false;
            }
        };
        SendSmsServiceImpl devSendSmsService = new SendSmsServiceImpl(devSys, dsl);

        int smsId = devSendSmsService.generateCode("13700000000");
        assertTrue(smsId > 0);

        int count = dsl.fetchCount(SmsCodeServiceImpl.Meta.TABLE_NAME,
                SmsCodeServiceImpl.Meta.PHONE.eq("13700000000"),
                SmsCodeServiceImpl.Meta.SMS_ID.eq(smsId));
        assertEquals(count, 1, "验证码必须写入数据库");
        assertTrue(smsCodeService.validate("13700000000", smsId, 123456), "非生产环境固定验证码为 123456");

        // 生产分支：验证码随机生成，同样必须落库
        int prodSmsId = sendSmsService.generateCode("13700000001");
        assertTrue(prodSmsId > 0);
        int prodCount = dsl.fetchCount(SmsCodeServiceImpl.Meta.TABLE_NAME,
                SmsCodeServiceImpl.Meta.PHONE.eq("13700000001"),
                SmsCodeServiceImpl.Meta.SMS_ID.eq(prodSmsId));
        assertEquals(prodCount, 1, "生产分支同样必须写入数据库");
    }

    /**
     * 用户信息：按用户ID批量取姓名与头像ID。
     */
    @Test
    public void testInfoUserIdToNameAndPhoto() {
        dsl.execute("insert into user_info (user_id, name, sex, profile_photo_id) values (?, ?, ?, ?)",
                6001L, "张三", 1, 101);
        dsl.execute("insert into user_info (user_id, name, sex, profile_photo_id) values (?, ?, ?, ?)",
                6002L, "李四", 2, 102);

        Map<Long, String> names = infoService.userIdToUserName(Set.of(6001L, 6002L));
        assertEquals(names.get(6001L), "张三");
        assertEquals(names.get(6002L), "李四");

        Map<Long, Integer> photos = infoService.userIdToProfilePhotoId(Set.of(6001L));
        assertEquals(photos.get(6001L), Integer.valueOf(101));
        assertNull(photos.get(6002L), "未查询的用户不应出现在结果中");

        assertTrue(infoService.userIdToUserName(Set.of()).isEmpty());
    }

    /**
     * 用户信息：字段映射完整性（select 两列时其余字段应为 null）。
     */
    @Test
    public void testInfoPartialSelectMapping() {
        dsl.execute("insert into user_info (user_id, name, sex, profile_photo_id) values (?, ?, ?, ?)",
                6010L, "王五", 1, 200);

        Map<Long, String> names = infoService.userIdToUserName(Set.of(6010L));
        assertEquals(names.get(6010L), "王五");

        Info row = dsl.select(InfoServiceImpl.Meta.USER_ID, InfoServiceImpl.Meta.NAME)
                .from(InfoServiceImpl.Meta.TABLE_NAME)
                .where(InfoServiceImpl.Meta.USER_ID.eq(6010L))
                .fetchOneInto(Info.class);
        assertNotNull(row);
        assertEquals(row.getUserId(), Long.valueOf(6010L));
        assertEquals(row.getName(), "王五");
        assertNull(row.getSex(), "未 select 的列不应被填充");
    }
}
