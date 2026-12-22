package com.minischeduler.service;

import com.minischeduler.dao.DependencyDao;
import com.minischeduler.exception.BizException;
import org.junit.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

/**
 * UT06：DependencyChecker 单元测试（不连数据库，使用内存桩 DAO）。
 */
public class DependencyCheckerTest {

    /** 只实现 findPrereqIds 的内存桩，用来测 assertNoCycle 的路径查找。 */
    private static class StubDependencyDao implements DependencyDao {
        private final Map<Long, List<Long>> prereqs;

        StubDependencyDao(Map<Long, List<Long>> prereqs) {
            this.prereqs = prereqs;
        }

        @Override
        public void insert(long taskId, long dependsOnTaskId) {
        }

        @Override
        public void delete(long taskId, long dependsOnTaskId) {
        }

        @Override
        public List<Long> findPrereqIds(long taskId) {
            return prereqs.getOrDefault(taskId, List.of());
        }

        @Override
        public List<Long> findDependentIds(long dependsOnTaskId) {
            return List.of();
        }

        @Override
        public boolean exists(long taskId, long dependsOnTaskId) {
            return false;
        }
    }

    private static Map<Long, List<Long>> edges(Object... pairs) {
        Map<Long, List<Long>> map = new HashMap<>();
        for (int i = 0; i < pairs.length; i += 2) {
            long from = (Long) pairs[i];
            @SuppressWarnings("unchecked")
            List<Long> to = (List<Long>) pairs[i + 1];
            map.put(from, to);
        }
        return map;
    }

    @Test
    public void test_hasCycle_directCycle_returnsTrue() {
        Map<Long, List<Long>> graph = edges(
                1L, List.of(2L),
                2L, List.of(1L));
        assertTrue(DependencyChecker.hasCycle(graph));
    }

    @Test
    public void test_hasCycle_indirectCycle_returnsTrue() {
        Map<Long, List<Long>> graph = edges(
                1L, List.of(2L),
                2L, List.of(3L),
                3L, List.of(1L));
        assertTrue(DependencyChecker.hasCycle(graph));
    }

    @Test
    public void test_hasCycle_selfDependency_returnsTrue() {
        Map<Long, List<Long>> graph = edges(1L, List.of(1L));
        assertTrue(DependencyChecker.hasCycle(graph));
    }

    @Test
    public void test_hasCycle_diamondDependency_returnsFalse() {
        // A→B、A→C、B→D、C→D（箭头表示“依赖”）
        Map<Long, List<Long>> graph = edges(
                1L, List.of(2L, 3L),
                2L, List.of(4L),
                3L, List.of(4L));
        assertFalse(DependencyChecker.hasCycle(graph));
    }

    @Test
    public void test_hasCycle_chainAndEmptyGraph_returnsFalse() {
        assertFalse(DependencyChecker.hasCycle(edges(
                1L, List.of(2L),
                2L, List.of(3L))));
        assertFalse(DependencyChecker.hasCycle(Map.of()));
        assertFalse(DependencyChecker.hasCycle(null));
    }

    @Test
    public void test_assertNoCycle_selfDependency_throws422() {
        DependencyChecker checker = new DependencyChecker(new StubDependencyDao(Map.of()));
        BizException e = assertThrows(BizException.class, () -> checker.assertNoCycle(7L, 7L));
        assertEquals(422, e.getCode());
    }

    @Test
    public void test_assertNoCycle_addingEdgeCreatesCycle_throws422WithPath() {
        // 已有 2 依赖 1；现在给 1 加前置 2 → 1→2→1 成环
        Map<Long, List<Long>> prereqs = new HashMap<>();
        prereqs.put(2L, List.of(1L));
        DependencyChecker checker = new DependencyChecker(new StubDependencyDao(prereqs));

        BizException e = assertThrows(BizException.class, () -> checker.assertNoCycle(1L, 2L));
        assertEquals(422, e.getCode());
        assertTrue("消息应包含环路径，实际: " + e.getMessage(), e.getMessage().contains("1 -> 2 -> 1"));
    }

    @Test
    public void test_assertNoCycle_indirectCycle_throws422() {
        // 已有 3 依赖 2、2 依赖 1；现在给 1 加前置 3 → 1→3→2→1 成环
        Map<Long, List<Long>> prereqs = new HashMap<>();
        prereqs.put(3L, List.of(2L));
        prereqs.put(2L, List.of(1L));
        DependencyChecker checker = new DependencyChecker(new StubDependencyDao(prereqs));

        BizException e = assertThrows(BizException.class, () -> checker.assertNoCycle(1L, 3L));
        assertEquals(422, e.getCode());
        assertTrue(e.getMessage().contains("1 -> 3 -> 2 -> 1"));
    }

    @Test
    public void test_assertNoCycle_diamondAndNormalEdge_allowed() {
        Map<Long, List<Long>> prereqs = new HashMap<>();
        prereqs.put(2L, List.of(3L, 4L));
        DependencyChecker checker = new DependencyChecker(new StubDependencyDao(prereqs));

        // 1 依赖 2，2 依赖 3、4：菱形/多前置都允许
        checker.assertNoCycle(1L, 2L);
        checker.assertNoCycle(1L, 5L);
    }
}
