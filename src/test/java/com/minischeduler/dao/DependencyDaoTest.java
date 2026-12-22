package com.minischeduler.dao;

import com.minischeduler.dao.jdbc.JdbcDependencyDao;
import com.minischeduler.dao.jdbc.JdbcTaskDao;
import com.minischeduler.exception.DaoException;
import com.minischeduler.model.Role;
import com.minischeduler.model.Task;
import com.minischeduler.model.User;
import org.junit.Before;
import org.junit.Test;

import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

/**
 * IT05：DependencyDao 集成测试（对应 JdbcDependencyDao，表 t_task_dependency）。
 *
 * <p>约定：insert(taskId, dependsOnTaskId) 表示“taskId 依赖 dependsOnTaskId”，
 * 即 dependsOnTaskId 是前置任务，taskId 是后置任务。
 */
public class DependencyDaoTest extends BaseJdbcTest {

    private DependencyDao dependencyDao;
    private TaskDao taskDao;
    private User owner;
    private Task taskA;
    private Task taskB;
    private Task taskC;
    private Task target;

    @Before
    public void setUp() {
        dependencyDao = new JdbcDependencyDao();
        taskDao = new JdbcTaskDao();
        owner = insertUser("owner", Role.DEVELOPER);
        taskA = insertTask("A");
        taskB = insertTask("B");
        taskC = insertTask("C");
        target = insertTask("T");
    }

    private Task insertTask(String name) {
        Task task = newTask(owner.getId(), name);
        taskDao.insert(task);
        return task;
    }

    @Test
    public void test_insert_andQueries_bothDirections() {
        // target 依赖 A：A 是前置，target 是后置
        dependencyDao.insert(target.getId(), taskA.getId());

        assertTrue(dependencyDao.exists(target.getId(), taskA.getId()));
        assertFalse("方向相反时不应存在这条边", dependencyDao.exists(taskA.getId(), target.getId()));
        assertEquals(List.of(taskA.getId()), dependencyDao.findPrereqIds(target.getId()));
        assertEquals(List.of(target.getId()), dependencyDao.findDependentIds(taskA.getId()));
        assertTrue(dependencyDao.findPrereqIds(taskA.getId()).isEmpty());
        assertTrue(dependencyDao.findDependentIds(target.getId()).isEmpty());
    }

    @Test
    public void test_findPrereqIds_orderedAscAndEmptyWhenNone() {
        // 故意按 C、A、B 的顺序建边，结果应按 id 升序
        dependencyDao.insert(target.getId(), taskC.getId());
        dependencyDao.insert(target.getId(), taskA.getId());
        dependencyDao.insert(target.getId(), taskB.getId());

        assertEquals(
                List.of(taskA.getId(), taskB.getId(), taskC.getId()),
                dependencyDao.findPrereqIds(target.getId())
        );
        assertTrue(dependencyDao.findPrereqIds(taskA.getId()).isEmpty());
        assertTrue("target 没有作为任何任务的前置，不应有后置任务", dependencyDao.findDependentIds(target.getId()).isEmpty());
    }

    @Test
    public void test_delete_removesEdge() {
        dependencyDao.insert(target.getId(), taskA.getId());
        dependencyDao.delete(target.getId(), taskA.getId());

        assertFalse(dependencyDao.exists(target.getId(), taskA.getId()));
        assertTrue(dependencyDao.findPrereqIds(target.getId()).isEmpty());
        assertTrue(dependencyDao.findDependentIds(taskA.getId()).isEmpty());

        // 重复删除同一条不存在的边不应报错
        dependencyDao.delete(target.getId(), taskA.getId());
    }

    @Test
    public void test_insert_duplicateEdge_throwsDaoException() {
        dependencyDao.insert(target.getId(), taskA.getId());

        // 复合主键 (task_id, depends_on_task_id) 冲突
        assertThrows(DaoException.class, () -> dependencyDao.insert(target.getId(), taskA.getId()));
    }

    @Test
    public void test_insert_selfDependency_throwsDaoException() {
        // 数据库 CHECK 约束 chk_dep_not_self 拦截自依赖
        assertThrows(DaoException.class, () -> dependencyDao.insert(taskA.getId(), taskA.getId()));
        assertFalse(dependencyDao.exists(taskA.getId(), taskA.getId()));
    }

    @Test
    public void test_deletePrereqTask_cascadeDeletesDependencyEdges() {
        dependencyDao.insert(taskB.getId(), taskA.getId());     // B 依赖 A
        dependencyDao.insert(target.getId(), taskA.getId());    // T 依赖 A

        // 删除前置任务 A，指向 A 的依赖边都应级联删除
        taskDao.deleteById(taskA.getId());

        assertFalse(dependencyDao.exists(taskB.getId(), taskA.getId()));
        assertTrue(dependencyDao.findPrereqIds(taskB.getId()).isEmpty());
        assertTrue(dependencyDao.findPrereqIds(target.getId()).isEmpty());
        assertTrue(dependencyDao.findDependentIds(taskA.getId()).isEmpty());
    }

    @Test
    public void test_deleteDependentTask_cascadeDeletesDependencyEdges() {
        dependencyDao.insert(target.getId(), taskC.getId());    // T 依赖 C

        // 删除后置任务 T，T 作为 task_id 的依赖边被级联删除
        taskDao.deleteById(target.getId());

        assertFalse(dependencyDao.exists(target.getId(), taskC.getId()));
        assertTrue(dependencyDao.findPrereqIds(target.getId()).isEmpty());
        assertTrue(dependencyDao.findDependentIds(taskC.getId()).isEmpty());
    }
}
