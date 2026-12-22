package com.minischeduler.dao;

import com.minischeduler.dao.jdbc.JdbcTagDao;
import com.minischeduler.dao.jdbc.JdbcTaskDao;
import com.minischeduler.model.Role;
import com.minischeduler.model.Tag;
import com.minischeduler.model.Task;
import com.minischeduler.model.User;
import org.junit.Before;
import org.junit.Test;

import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

/**
 * IT03：TagDao 集成测试（对应 JdbcTagDao，含 t_tag 与 t_task_tag 两张表）。
 */
public class TagDaoTest extends BaseJdbcTest {

    private TagDao tagDao;
    private TaskDao taskDao;
    private User owner;

    @Before
    public void setUp() {
        tagDao = new JdbcTagDao();
        taskDao = new JdbcTaskDao();
        owner = insertUser("owner", Role.DEVELOPER);
    }

    /** 插入一个属于 owner 的任务，返回已回填 id 的任务对象。 */
    private Task insertTask(String name) {
        Task task = newTask(owner.getId(), name);
        taskDao.insert(task);
        return task;
    }

    @Test
    public void test_findOrCreate_sameNameTwice_returnsSameId() {
        long first = tagDao.findOrCreate("backup");
        long second = tagDao.findOrCreate("backup");

        assertTrue(first > 0);
        assertEquals("同名标签第二次应返回同一个 id", first, second);
    }

    @Test
    public void test_findOrCreate_newTag_isCreatedAndCanBeQueried() {
        long tagId = tagDao.findOrCreate("nightly");
        Task task = insertTask("t1");
        tagDao.bind(task.getId(), tagId);

        List<Tag> tags = tagDao.findByTaskId(task.getId());
        assertEquals(1, tags.size());
        Tag tag = tags.get(0);
        assertEquals(tagId, tag.getId());
        assertEquals("nightly", tag.getName());
        assertNotNull(tag.getCreatedAt());
    }

    @Test
    public void test_bindAndFindByTaskId_returnsTagsOrderedByIdAsc() {
        long tagA = tagDao.findOrCreate("alpha");
        long tagB = tagDao.findOrCreate("beta");
        long tagC = tagDao.findOrCreate("gamma");
        Task task = insertTask("t1");

        // 故意按 C、A、B 的倒序绑定，验证结果按标签 id 升序而不是绑定顺序
        tagDao.bind(task.getId(), tagC);
        tagDao.bind(task.getId(), tagA);
        tagDao.bind(task.getId(), tagB);

        List<Tag> tags = tagDao.findByTaskId(task.getId());
        assertEquals(3, tags.size());
        assertEquals(tagA, tags.get(0).getId());
        assertEquals(tagB, tags.get(1).getId());
        assertEquals(tagC, tags.get(2).getId());
        assertEquals("alpha", tags.get(0).getName());
        assertEquals("beta", tags.get(1).getName());
        assertEquals("gamma", tags.get(2).getName());
    }

    @Test
    public void test_bind_duplicateBind_isIdempotent() {
        long tagId = tagDao.findOrCreate("dup");
        Task task = insertTask("t1");

        tagDao.bind(task.getId(), tagId);
        tagDao.bind(task.getId(), tagId);

        List<Tag> tags = tagDao.findByTaskId(task.getId());
        assertEquals("重复绑定不能产生两条关联记录", 1, tags.size());
    }

    @Test
    public void test_unbindAll_removesAllTagsButKeepsTagDictionary() {
        long tagA = tagDao.findOrCreate("alpha");
        long tagB = tagDao.findOrCreate("beta");
        Task task = insertTask("t1");
        tagDao.bind(task.getId(), tagA);
        tagDao.bind(task.getId(), tagB);

        tagDao.unbindAll(task.getId());

        assertTrue(tagDao.findByTaskId(task.getId()).isEmpty());
        // 解绑只删关联表，标签字典本身仍在
        assertEquals(tagA, tagDao.findOrCreate("alpha"));
        assertEquals(tagB, tagDao.findOrCreate("beta"));
    }

    @Test
    public void test_deleteTask_cascadeDeletesTaskTag() {
        long tagId = tagDao.findOrCreate("cascade");
        Task task = insertTask("t1");
        tagDao.bind(task.getId(), tagId);

        taskDao.deleteById(task.getId());

        assertTrue("删除任务后关联表记录应被级联删除", tagDao.findByTaskId(task.getId()).isEmpty());
        // 标签本身不被级联删除
        assertEquals(tagId, tagDao.findOrCreate("cascade"));
    }
}
