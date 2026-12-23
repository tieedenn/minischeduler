package com.minischeduler.server;

import com.minischeduler.client.ServerConnection;
import com.minischeduler.dao.BaseJdbcTest;
import com.minischeduler.dao.DependencyDao;
import com.minischeduler.dao.TagDao;
import com.minischeduler.dao.TaskDao;
import com.minischeduler.dao.TaskRunDao;
import com.minischeduler.dao.jdbc.JdbcDependencyDao;
import com.minischeduler.dao.jdbc.JdbcTagDao;
import com.minischeduler.dao.jdbc.JdbcTaskDao;
import com.minischeduler.dao.jdbc.JdbcTaskRunDao;
import com.minischeduler.model.RunStatus;
import com.minischeduler.model.TaskRun;
import com.minischeduler.service.AuthService;
import com.minischeduler.service.impl.AuthServiceImpl;
import com.minischeduler.service.ExecutionService;
import com.minischeduler.service.impl.ExecutionServiceImpl;
import com.minischeduler.service.impl.NotifyServiceImpl;
import com.minischeduler.service.TaskService;
import com.minischeduler.service.impl.TaskServiceImpl;
import com.minischeduler.util.ProtocolCodec;
import com.minischeduler.util.RunningTaskRegistry;
import com.minischeduler.util.ThreadPoolManager;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import java.io.IOException;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

/**
 * IT10：Socket 端到端集成测试（连接 minischeduler_test）。
 *
 * <p>在随机空闲端口启动真实的服务端组件（ServerSocket + ClientHandler + CommandDispatcher + Service），
 * 用真实的 ServerConnection 走完整 Socket 协议链路。
 */
public class SocketEndToEndTest extends BaseJdbcTest {

    private ThreadPoolManager pool;
    private RunningTaskRegistry registry;
    private TaskRunDao runDao;
    private ServerSocket serverSocket;
    private Thread acceptor;
    private volatile boolean running;
    private int port;

    @Before
    public void setUp() throws IOException {
        pool = new ThreadPoolManager();
        registry = new RunningTaskRegistry();
        TaskDao taskDao = new JdbcTaskDao();
        runDao = new JdbcTaskRunDao();
        DependencyDao dependencyDao = new JdbcDependencyDao();
        TagDao tagDao = new JdbcTagDao();

        ExecutionService executionService = new ExecutionServiceImpl(
                taskDao, runDao, dependencyDao, new NotifyServiceImpl(), pool, registry);
        TaskService taskService = new TaskServiceImpl(taskDao, tagDao, dependencyDao, runDao, registry);
        AuthService authService = new AuthServiceImpl();
        CommandDispatcher dispatcher = new CommandDispatcher(authService, taskService, executionService);

        serverSocket = new ServerSocket(0);
        port = serverSocket.getLocalPort();
        running = true;
        acceptor = new Thread(() -> {
            while (running) {
                try {
                    Socket socket = serverSocket.accept();
                    pool.getClientPool().submit(new ClientHandler(socket, dispatcher));
                } catch (IOException e) {
                    break;      // 测试结束时 serverSocket 被关闭
                }
            }
        }, "test-acceptor");
        acceptor.setDaemon(true);
        acceptor.start();
    }

    @After
    public void tearDown() throws Exception {
        running = false;
        serverSocket.close();
        pool.shutdownNow();
        acceptor.join(2000);
    }

    private ServerConnection connect() throws IOException {
        return new ServerConnection("127.0.0.1", port);
    }

    private static ProtocolCodec.Response send(ServerConnection conn, String command, String... kv)
            throws IOException {
        Map<String, String> params = new LinkedHashMap<>();
        for (int i = 0; i + 1 < kv.length; i += 2) {
            params.put(kv[i], kv[i + 1]);
        }
        return conn.send(new ProtocolCodec.Request(command, params));
    }

    private static String get(Map<String, String> row, String key) {
        String value = row.get(key);
        return value == null ? "" : value;
    }

    private static void waitUntil(String description, long timeoutMs, BooleanSupplier condition)
            throws InterruptedException {
        long deadline = System.currentTimeMillis() + timeoutMs;
        while (System.currentTimeMillis() < deadline) {
            if (condition.getAsBoolean()) {
                return;
            }
            Thread.sleep(50);
        }
        fail("等待超时: " + description);
    }

    @Test
    public void test_register_acceptsNumericUsernameAndShortPassword() throws Exception {
        try (ServerConnection conn = connect()) {
            ProtocolCodec.Response register = send(conn, "REGISTER",
                    "username", "12345", "password", "1");
            assertTrue("纯数字用户名和 1 位数字密码应允许注册: " + register.getMessage(), register.isOk());

            ProtocolCodec.Response login = send(conn, "LOGIN",
                    "username", "12345", "password", "1");
            assertTrue("应能用纯数字账号登录: " + login.getMessage(), login.isOk());
            assertEquals("12345", get(login.getRows().get(0), "username"));
        }
    }

    @Test
    public void test_fullFlow_loginAddListRunQuery() throws Exception {
        try (ServerConnection conn = connect()) {
            // 未登录执行受限命令返回 401
            ProtocolCodec.Response unauth = send(conn, "TASK_LIST");
            assertFalse(unauth.isOk());
            assertEquals(401, unauth.getCode());

            ProtocolCodec.Response ping = send(conn, "PING");
            assertTrue(ping.isOk());
            assertEquals("PONG", get(ping.getRows().get(0), "status"));

            ProtocolCodec.Response register = send(conn, "REGISTER",
                    "username", "alice", "password", "pass123");
            assertTrue("注册应成功: " + register.getMessage(), register.isOk());
            assertTrue(Long.parseLong(get(register.getRows().get(0), "userId")) > 0);

            ProtocolCodec.Response login = send(conn, "LOGIN",
                    "username", "alice", "password", "pass123");
            assertTrue(login.isOk());
            assertEquals("alice", get(login.getRows().get(0), "username"));
            assertEquals("DEVELOPER", get(login.getRows().get(0), "role"));

            // 重复登录返回 400
            ProtocolCodec.Response relogin = send(conn, "LOGIN",
                    "username", "alice", "password", "pass123");
            assertFalse(relogin.isOk());
            assertEquals(400, relogin.getCode());

            // 新建任务（名称含竖线，验证转义）
            ProtocolCodec.Response add = send(conn, "TASK_ADD",
                    "name", "端到端|任务",
                    "type", "BUILTIN",
                    "params", "PRINT:hello",
                    "scheduleType", "FIXED_RATE",
                    "scheduleExpr", "3600",
                    "timeout", "5",
                    "retry", "0",
                    "tags", "e2e,test");
            assertTrue("创建任务应成功: " + add.getMessage(), add.isOk());
            long taskId = Long.parseLong(get(add.getRows().get(0), "taskId"));
            assertFalse(get(add.getRows().get(0), "nextRunTime").isEmpty());

            ProtocolCodec.Response list = send(conn, "TASK_LIST");
            assertTrue(list.isOk());
            assertEquals(1, list.getRows().size());
            Map<String, String> row = list.getRows().get(0);
            assertEquals(String.valueOf(taskId), get(row, "id"));
            assertEquals("端到端|任务", get(row, "name"));
            assertEquals("FIXED_RATE 3600", get(row, "schedule"));
            assertEquals("1", get(row, "enabled"));

            ProtocolCodec.Response get = send(conn, "TASK_GET", "id", String.valueOf(taskId));
            assertTrue(get.isOk());
            assertEquals("PRINT:hello", get(get.getRows().get(0), "params"));
            assertEquals("e2e,test", get(get.getRows().get(0), "tags"));

            // 手动触发并等待执行完成
            ProtocolCodec.Response runResp = send(conn, "TASK_RUN", "id", String.valueOf(taskId));
            assertTrue("手动触发应成功: " + runResp.getMessage(), runResp.isOk());
            long runId = Long.parseLong(get(runResp.getRows().get(0), "runId"));

            waitUntil("任务执行成功", 5000, () -> {
                TaskRun run = runDao.findById(runId);
                return run != null && run.getStatus() == RunStatus.SUCCESS;
            });

            ProtocolCodec.Response runList = send(conn, "RUN_LIST",
                    "taskId", String.valueOf(taskId), "limit", "5");
            assertTrue(runList.isOk());
            assertEquals(1, runList.getRows().size());
            assertEquals("SUCCESS", get(runList.getRows().get(0), "status"));
            assertEquals("MANUAL", get(runList.getRows().get(0), "triggerSource"));

            ProtocolCodec.Response runGet = send(conn, "RUN_GET", "runId", String.valueOf(runId));
            assertTrue(runGet.isOk());
            assertEquals("hello", get(runGet.getRows().get(0), "output"));
            assertEquals("SUCCESS", get(runGet.getRows().get(0), "status"));

            ProtocolCodec.Response logout = send(conn, "LOGOUT");
            assertTrue(logout.isOk());
            assertEquals(401, send(conn, "WHOAMI").getCode());
        }
    }

    @Test
    public void test_twoClientsTriggerSameLongTask_secondGets409() throws Exception {
        try (ServerConnection setup = connect()) {
            assertTrue(send(setup, "REGISTER", "username", "bob", "password", "pass123").isOk());
            assertTrue(send(setup, "LOGIN", "username", "bob", "password", "pass123").isOk());
            ProtocolCodec.Response add = send(setup, "TASK_ADD",
                    "name", "长任务", "type", "BUILTIN", "params", "SLEEP:1000",
                    "scheduleType", "FIXED_RATE", "scheduleExpr", "3600", "timeout", "5");
            assertTrue(add.isOk());
            long taskId = Long.parseLong(get(add.getRows().get(0), "taskId"));

            try (ServerConnection c1 = connect(); ServerConnection c2 = connect()) {
                assertTrue(send(c1, "LOGIN", "username", "bob", "password", "pass123").isOk());
                assertTrue(send(c2, "LOGIN", "username", "bob", "password", "pass123").isOk());

                ProtocolCodec.Response first = send(c1, "TASK_RUN", "id", String.valueOf(taskId));
                assertTrue("第一个手动触发应成功: " + first.getMessage(), first.isOk());
                ProtocolCodec.Response second = send(c2, "TASK_RUN", "id", String.valueOf(taskId));
                assertFalse("任务运行中第二个手动触发应失败", second.isOk());
                assertEquals(409, second.getCode());

                long runId = Long.parseLong(get(first.getRows().get(0), "runId"));
                waitUntil("长任务执行结束", 5000, () -> {
                    TaskRun run = runDao.findById(runId);
                    return run != null && run.getStatus() == RunStatus.SUCCESS;
                });
            }
        }
    }

    @Test
    public void test_permissionAndUnknownCommand() throws Exception {
        long aliceTaskId;
        try (ServerConnection alice = connect()) {
            assertTrue(send(alice, "REGISTER", "username", "alice2", "password", "pass123").isOk());
            assertTrue(send(alice, "LOGIN", "username", "alice2", "password", "pass123").isOk());
            ProtocolCodec.Response add = send(alice, "TASK_ADD",
                    "name", "私有任务", "type", "BUILTIN", "params", "PRINT:x",
                    "scheduleType", "FIXED_RATE", "scheduleExpr", "3600");
            assertTrue(add.isOk());
            aliceTaskId = Long.parseLong(get(add.getRows().get(0), "taskId"));

            // 未知命令：协议解析层返回 400
            ProtocolCodec.Response unknown = send(alice, "NOT_A_COMMAND");
            assertFalse(unknown.isOk());
            assertEquals(400, unknown.getCode());
        }

        try (ServerConnection carol = connect()) {
            assertTrue(send(carol, "REGISTER", "username", "carol", "password", "pass123").isOk());
            assertTrue(send(carol, "LOGIN", "username", "carol", "password", "pass123").isOk());
            ProtocolCodec.Response get = send(carol, "TASK_GET", "id", String.valueOf(aliceTaskId));
            assertFalse(get.isOk());
            assertEquals(403, get.getCode());
            ProtocolCodec.Response run = send(carol, "TASK_RUN", "id", String.valueOf(aliceTaskId));
            assertFalse(run.isOk());
            assertEquals(403, run.getCode());
            ProtocolCodec.Response list = send(carol, "TASK_LIST", "all", "1");
            assertFalse(list.isOk());
            assertEquals(403, list.getCode());
        }
    }
}
