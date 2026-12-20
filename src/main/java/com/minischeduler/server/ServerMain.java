package com.minischeduler.server;

/**
 * 服务端入口（骨架）。
 *
 * <p>计划启动顺序（见规格说明书 7.2 节）：
 * 加载 db.properties → 初始化 ThreadPoolManager → SchedulerService.recover() 重算下次执行时间
 * → 启动调度线程 → 启动 ServerSocket 接受连接。
 */
public class ServerMain {

    public static void main(String[] args) {
        // TODO D8~D9：启动顺序与优雅停机待实现
        System.out.println("MiniScheduler 服务端骨架：尚未实现");
    }
}
