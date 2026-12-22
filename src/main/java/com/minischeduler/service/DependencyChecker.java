package com.minischeduler.service;

import com.minischeduler.dao.DependencyDao;
import com.minischeduler.dao.jdbc.JdbcDependencyDao;
import com.minischeduler.exception.BizException;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * 依赖环检测器。
 *
 * <p>提供两个入口：
 * <ul>
 *   <li>{@link #hasCycle(Map)}：纯函数，三色标记 DFS 判断有向图是否有环，供单元测试直接使用；</li>
 *   <li>{@link #assertNoCycle(long, long)}：查库版本，判断“taskId 依赖 prereqId”这条新边
 *       加入后是否会成环；成环抛 {@link BizException}(422) 并在消息中给出环路径。</li>
 * </ul>
 *
 * <p>边方向：map 的 key 是下游任务 id，value 是它依赖的前置任务 id 列表；
 * 因此判断新增边是否成环，等价于从 prereqId 出发沿“前置→更前置”方向能否到达 taskId。
 */
public class DependencyChecker {

    private final DependencyDao dependencyDao;

    public DependencyChecker(DependencyDao dependencyDao) {
        this.dependencyDao = Objects.requireNonNull(dependencyDao, "dependencyDao");
    }

    public DependencyChecker() {
        this(new JdbcDependencyDao());
    }

    /**
     * 纯函数：判断依赖图是否存在环（允许菱形依赖）。
     *
     * @param edges 依赖图：key 为任务 id，value 为其直接前置任务 id 列表
     * @return true 表示存在环（含自依赖），false 表示无环
     */
    public static boolean hasCycle(Map<Long, List<Long>> edges) {
        if (edges == null || edges.isEmpty()) {
            return false;
        }
        // 0/缺省=未访问（白），1=访问中（灰），2=已完成（黑）
        Map<Long, Integer> color = new HashMap<>();
        for (Long node : edges.keySet()) {
            if (color.getOrDefault(node, 0) == 0 && dfsCycle(node, edges, color)) {
                return true;
            }
        }
        return false;
    }

    private static boolean dfsCycle(Long node, Map<Long, List<Long>> edges, Map<Long, Integer> color) {
        color.put(node, 1);
        List<Long> prereqs = edges.get(node);
        if (prereqs != null) {
            for (Long prereq : prereqs) {
                if (prereq == null) {
                    continue;
                }
                int state = color.getOrDefault(prereq, 0);
                if (state == 1) {
                    return true;   // 回到当前 DFS 路径上的节点，成环
                }
                if (state == 0 && dfsCycle(prereq, edges, color)) {
                    return true;
                }
            }
        }
        color.put(node, 2);
        return false;
    }

    /**
     * 查库校验：新增“taskId 依赖 prereqId”后不得成环。
     *
     * @param taskId   下游任务 id
     * @param prereqId 新增的前置任务 id
     * @throws BizException 自依赖或加入后成环时抛 422
     */
    public void assertNoCycle(long taskId, long prereqId) {
        if (taskId == prereqId) {
            throw new BizException(422, "任务不能依赖自己: " + taskId);
        }
        List<Long> path = new ArrayList<>();
        Set<Long> visited = new HashSet<>();
        if (reachable(prereqId, taskId, visited, path)) {
            // path 从 prereqId 到 taskId，补上起点 taskId 形成完整环路径
            StringBuilder sb = new StringBuilder().append(taskId);
            for (Long id : path) {
                sb.append(" -> ").append(id);
            }
            throw new BizException(422, "依赖关系成环: " + sb);
        }
    }

    /**
     * 从 current 沿“前置→更前置”方向查找 target，成功时 path 保存从 current 到 target 的节点序列。
     */
    private boolean reachable(long current, long target, Set<Long> visited, List<Long> path) {
        path.add(current);
        if (current == target) {
            return true;
        }
        if (visited.add(current)) {
            for (Long prereq : dependencyDao.findPrereqIds(current)) {
                if (prereq == null) {
                    continue;
                }
                if (reachable(prereq, target, visited, path)) {
                    return true;
                }
            }
        }
        path.remove(path.size() - 1);
        return false;
    }
}
