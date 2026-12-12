package io.github.seenings.file;

import io.github.seenings.file.enumeration.StorageType;
import io.github.seenings.file.service.impl.FilePOServiceImpl;
import io.github.seenings.photo.service.impl.PhotoPOServiceImpl;
import org.jooq.DSLContext;
import org.jooq.SQLDialect;
import org.jooq.impl.DSL;
import org.testng.annotations.AfterClass;
import org.testng.annotations.BeforeClass;
import org.testng.annotations.Test;

import java.sql.Connection;
import java.sql.DriverManager;
import java.util.Set;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertNotNull;
import static org.testng.Assert.assertTrue;

/**
 * 验证 seen-file 持久化层切换到 jOOQ 后逻辑一致。
 */
public class FileJooqTest {
    private Connection connection;
    private DSLContext dsl;
    private FilePOServiceImpl fileService;
    private PhotoPOServiceImpl photoService;

    @BeforeClass
    public void setUp() throws Exception {
        connection = DriverManager.getConnection("jdbc:h2:mem:filedb;DB_CLOSE_DELAY=-1", "sa", "");
        dsl = DSL.using(connection, SQLDialect.H2);
        dsl.execute("create table file (id int auto_increment primary key, storage_type int, path varchar(255), name varchar(255))");
        dsl.execute("create table photo (id int auto_increment primary key, file_id int)");

        fileService = new FilePOServiceImpl(dsl);
        photoService = new PhotoPOServiceImpl(dsl);
    }

    @AfterClass(alwaysRun = true)
    public void tearDown() throws Exception {
        if (connection != null) {
            connection.close();
        }
    }

    @Test
    public void testFileSetAndQueries() {
        Integer id = fileService.set(StorageType.MINIO, "/path/a.png", "a.png");
        assertNotNull(id);
        assertTrue(id > 0);
        assertEquals(fileService.idToStorageType(Set.of(id)).get(id), StorageType.MINIO);
        assertEquals(fileService.idToPath(Set.of(id)).get(id), "/path/a.png");
        assertEquals(fileService.idToName(Set.of(id)).get(id), "a.png");
        assertTrue(fileService.idToName(null).isEmpty());
    }

    @Test
    public void testPhotoSetAndQuery() {
        Integer id = photoService.set(5);
        assertNotNull(id);
        assertTrue(id > 0);
        assertEquals(photoService.idToFileId(Set.of(id)).get(id), Integer.valueOf(5));
    }
}
