package com.minischeduler.server;

import com.minischeduler.dao.DependencyDao;
import com.minischeduler.dao.TagDao;
import com.minischeduler.dao.TaskDao;
import com.minischeduler.dao.TaskRunDao;
import com.minischeduler.dao.jdbc.JdbcDependencyDao;
import com.minischeduler.dao.jdbc.JdbcTagDao;
import com.minischeduler.dao.jdbc.JdbcTaskDao;
import com.minischeduler.dao.jdbc.JdbcTaskRunDao;
import com.minischeduler.service.AuthService;
import com.minischeduler.service.impl.AuthServiceImpl;
import com.minischeduler.service.ExecutionService;
import com.minischeduler.service.impl.ExecutionServiceImpl;
import com.minischeduler.service.NotifyService;
import com.minischeduler.service.impl.NotifyServiceImpl;
import com.minischeduler.service.SchedulerService;
import com.minischeduler.service.impl.SchedulerServiceImpl;
import com.minischeduler.service.TaskService;
import com.minischeduler.service.impl.TaskServiceImpl;
import com.minischeduler.util.DbUtil;
import com.minischeduler.util.ProtocolCodec;
import com.minischeduler.util.RunningTaskRegistry;
import com.minischeduler.util.ThreadPoolManager;

import java.io.IOException;
import java.io.OutputStream;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 服务端入口：按规格书 7.2 的顺序启动与优雅停机。
 *
 * <p>启动顺序：加载 db.yml（DbUtil） → 初始化 ThreadPoolManager 与各 Service →
 * SchedulerService.recover() 重算 next_run_time → 启动调度线程 → 启动 ServerSocket 接受连接。
 *
 * <p>停机顺序：关闭 ServerSocket 停止接受新连接 → 停止调度线程 → 关闭执行池并等待最多 10 秒
 * → 关闭超时池与客户端线程池。
 */
public class ServerMain {

    private ServerMain() {
    }

    public static void main(String[] args) {
        int port = resolvePort(args);

        ThreadPoolManager poolManager = new ThreadPoolManager();
        RunningTaskRegistry runningTasks = new RunningTaskRegistry();

        // 装配依赖：DAO 实例在多个 Service 间共享，运行中任务登记表也由 TaskService 与 ExecutionService 共享
        TaskDao taskDao = new JdbcTaskDao();
        TaskRunDao taskRunDao = new JdbcTaskRunDao();
        DependencyDao dependencyDao = new JdbcDependencyDao();
        TagDao tagDao = new JdbcTagDao();

        NotifyService notifyService = new NotifyServiceImpl();
        ExecutionService executionService = new ExecutionServiceImpl(
                taskDao, taskRunDao, dependencyDao, notifyService, poolManager, runningTasks);
        TaskService taskService = new TaskServiceImpl(
                taskDao, tagDao, dependencyDao, taskRunDao, runningTasks);
        AuthService authService = new AuthServiceImpl();
        SchedulerService schedulerService = new SchedulerServiceImpl(taskDao, executionService, poolManager);
        CommandDispatcher dispatcher = new CommandDispatcher(authService, taskService, executionService);

        // 启动恢复与调度线程（失败时也要关闭线程池）
        try {
            schedulerService.recover();
            schedulerService.start();
        } catch (RuntimeException e) {
            System.err.println("服务端启动失败（恢复调度状态）: " + e.getMessage());
            poolManager.shutdown();
            return;
        }

        ServerSocket serverSocket;
        try {
            serverSocket = new ServerSocket(port);
        } catch (IOException e) {
            System.err.println("服务端启动失败，无法监听端口 " + port + ": " + e.getMessage());
            schedulerService.shutdown();
            return;
        }

        AtomicBoolean stopping = new AtomicBoolean(false);
        Runnable shutdown = () -> {
            if (!stopping.compareAndSet(false, true)) {
                return;
            }
            System.out.println("正在关闭 MiniScheduler 服务端...");
            try {
                serverSocket.close();
            } catch (IOException ignored) {
                // 关闭监听套接字失败不影响后续清理
            }
            schedulerService.shutdown();
            poolManager.shutdown();
            System.out.println("MiniScheduler 服务端已停止");
        };
        Runtime.getRuntime().addShutdownHook(new Thread(shutdown, "shutdown-hook"));

        System.out.println("MiniScheduler 服务端已启动，监听端口 " + port);
        try {
            while (!stopping.get()) {
                Socket socket;
                try {
                    socket = serverSocket.accept();
                } catch (IOException e) {
                    if (stopping.get() || serverSocket.isClosed()) {
                        break;
                    }
                    System.err.println("[服务端] 接受连接失败: " + e.getMessage());
                    continue;
                }
                try {
                    poolManager.getClientPool().submit(new ClientHandler(socket, dispatcher));
                } catch (RejectedExecutionException e) {
                    // 客户端线程池已满：尽量返回 500 后关闭连接
                    try (Socket s = socket; OutputStream out = s.getOutputStream()) {
                        String err = ProtocolCodec.encodeResponse(
                                ProtocolCodec.Response.err(500, "服务繁忙，请稍后重试"));
                        out.write(err.getBytes(StandardCharsets.UTF_8));
                        out.flush();
                    } catch (IOException ignored) {
                        // 忽略关闭异常
                    }
                }
            }
        } finally {
            shutdown.run();
        }
    }

    /** 端口优先级：命令行参数 > db.yml 的 server.port > 9000。 */
    private static int resolvePort(String[] args) {
        if (args != null && args.length > 0) {
            try {
                int port = Integer.parseInt(args[0].trim());
                if (port >= 1 && port <= 65535) {
                    return port;
                }
                System.err.println("启动参数端口超出范围，忽略并使用 db.yml 配置: " + args[0]);
            } catch (NumberFormatException e) {
                System.err.println("启动参数端口不是整数，忽略并使用 db.yml 配置: " + args[0]);
            }
        }
        return DbUtil.getServerPort();
    }
}
