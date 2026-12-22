package com.minischeduler.dao;

import com.minischeduler.dao.jdbc.JdbcUserDao;
import com.minischeduler.exception.DaoException;
import com.minischeduler.model.AdminUser;
import com.minischeduler.model.DeveloperUser;
import com.minischeduler.model.Role;
import com.minischeduler.model.User;
import org.junit.Before;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

/**
 * IT01：UserDao 集成测试（对应 JdbcUserDao）。
 */
public class UserDaoTest extends BaseJdbcTest {

    private UserDao userDao;

    @Before
    public void setUp() {
        userDao = new JdbcUserDao();
    }

    @Test
    public void test_insertAndFindByUsername_fieldsConsistent() {
        User user = newUser("admin_it", Role.ADMIN);
        long id = userDao.insert(user);

        assertTrue(id > 0);
        assertEquals(id, user.getId());

        User loaded = userDao.findByUsername("admin_it");
        assertNotNull(loaded);
        assertEquals(id, loaded.getId());
        assertEquals("admin_it", loaded.getUsername());
        assertEquals("hash-admin_it", loaded.getPasswordHash());
        assertEquals("salt-admin_it", loaded.getSalt());
        assertEquals(Role.ADMIN, loaded.getRole());
        assertTrue("ADMIN 角色应映射为 AdminUser 子类", loaded instanceof AdminUser);
        assertNotNull(loaded.getCreatedAt());
    }

    @Test
    public void test_insertDeveloper_findByUsernameReturnsDeveloperUser() {
        User user = newUser("dev_it", Role.DEVELOPER);
        long id = userDao.insert(user);

        User loaded = userDao.findByUsername("dev_it");
        assertNotNull(loaded);
        assertEquals(id, loaded.getId());
        assertEquals(Role.DEVELOPER, loaded.getRole());
        assertTrue("DEVELOPER 角色应映射为 DeveloperUser 子类", loaded instanceof DeveloperUser);
    }

    @Test
    public void test_findByUsername_notExists_returnsNull() {
        assertNull(userDao.findByUsername("nobody_xyz"));
    }

    @Test
    public void test_findById_foundAndNotFound() {
        User user = newUser("by_id", Role.DEVELOPER);
        long id = userDao.insert(user);

        User loaded = userDao.findById(id);
        assertNotNull(loaded);
        assertEquals("by_id", loaded.getUsername());
        assertEquals(id, loaded.getId());

        assertNull(userDao.findById(id + 10000));
    }

    @Test
    public void test_existsByUsername_trueAndFalse() {
        userDao.insert(newUser("exists_user", Role.DEVELOPER));

        assertTrue(userDao.existsByUsername("exists_user"));
        assertFalse(userDao.existsByUsername("not_exists_user"));
    }

    @Test
    public void test_insertDuplicateUsername_throwsDaoException() {
        userDao.insert(newUser("dup_user", Role.DEVELOPER));

        // 第二次插入同名用户会触发 uk_user_username 唯一索引冲突
        assertThrows(DaoException.class, () -> userDao.insert(newUser("dup_user", Role.DEVELOPER)));
    }
}
