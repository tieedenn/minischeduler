# MiniScheduler 轻量定时任务调度中心

Java 程序设计综合课程设计。一个用 **JDK 25 + JDBC + Socket** 手写的迷你定时任务调度服务：通过控制台客户端注册和管理定时任务（Shell 命令 / HTTP 请求 / 内置任务），服务端按时触发、线程池执行、超时中断、失败重试与退避、优先级隔离、任务依赖触发、失败告警，并把每次执行记录写入 MySQL 供查询。

> 不使用 Spring / MyBatis / Maven，全部业务代码基于 JDK 标准库与 MySQL JDBC 驱动手写，重点展示面向对象设计、多线程、网络编程、JDBC 与单元测试。

## 功能概览

| 编号 | 功能 | 说明 |
|---|---|---|
| F01 | 账号与权限 | 注册 / 登录；普通开发者只能管理自己的任务，管理员可管理全部任务 |
| F02 | 任务管理 | 新建、修改、启停、删除；三种任务类型：`SHELL` / `HTTP` / `BUILTIN`；支持标签 |
| F03 | 调度触发 | 一次性 `ONCE`、固定间隔 `FIXED_RATE`、每日定点 `DAILY`、5 段 `CRON` |
| F04 | 执行与容错 | 优先级线程池隔离、超时强制中断、指数退避重试、同任务防并发重入 |
| F05 | 失败通知 | 连续失败达到阈值才告警，支持静默期；通知渠道走接口，目前为控制台 + 数据库 |
| F06 | 查询与手动触发 | 查询任务列表、执行历史、单次执行详情；手动立即执行（不改变原调度计划） |
| F07 | 任务依赖 | 简版 DAG：前置任务全部成功后触发后置任务，建边时 DFS 环检测 |

## 技术栈与环境

| 项目 | 版本 / 说明 |
|---|---|
| JDK | 25（LTS），Language Level 25（代码语法下限 17） |
| 数据库 | MySQL 8.0 及以上 |
| JDBC 驱动 | `mysql-connector-j-9.7.0.jar`（驱动类 `com.mysql.cj.jdbc.Driver`） |
| YAML 解析 | SnakeYAML 2.7（`snakeyaml-2.7.jar`，Apache-2.0 许可，用于读取 `db.yml`） |
| 测试框架 | JUnit 4.13.2 + `hamcrest-core-1.3.jar`（手动放入 `lib/`） |
| 工程形态 | 纯 IDEA 工程（不使用 Maven，不在父项目里混入其他构建文件） |
| 运行平台 | Windows 10/11 为主（`SHELL` 任务在 Windows 用 `cmd /c`，Linux/macOS 用 `sh -c`） |

## 项目结构

```
minischeduler/
├── lib/                        第三方 jar：mysql-connector-j-9.7.0.jar、snakeyaml-2.7.jar、junit-4.13.2.jar、hamcrest-core-1.3.jar
├── sql/
│   ├── schema.sql              建库建表 + 预置管理员及示例任务（正式库 minischeduler）
│   └── init_test_db.sql        测试库 minischeduler_test 建库建表（集成测试用，不预置数据）
├── src/
│   ├── main/java/com/minischeduler/
│   │   ├── client/             ClientMain、CommandLine、ServerConnection、CardRenderer、Ansi
│   │   ├── server/             ServerMain、ClientHandler、CommandDispatcher、Session
│   │   ├── service/            AuthService、TaskService、SchedulerService、ExecutionService、NotifyService、DependencyChecker、TaskForm
│   │   │   └── impl/           上述 Service 接口的实现类（AuthServiceImpl、TaskServiceImpl 等）
│   │   ├── dao/                UserDao、TaskDao、TaskRunDao、TagDao、DependencyDao、NotificationDao
│   │   │   └── jdbc/           上述 DAO 的 JDBC 实现
│   │   ├── model/              User / AdminUser / DeveloperUser、Task、TaskRun、Tag、Notification、枚举
│   │   ├── executor/           TaskExecutor、AbstractTaskExecutor、Shell/Http/Builtin 执行器、ExecutorFactory、TaskContext、ExecResult
│   │   ├── schedule/           Schedule、Once/FixedRate/Daily/CronSchedule、CronExpression、ScheduleFactory
│   │   ├── notify/             NotifyChannel、ConsoleNotifyChannel、DbNotifyChannel
│   │   ├── util/               DbUtil、PasswordUtil、RetryPolicy 及实现、ProtocolCodec、RunningTaskRegistry、ThreadPoolManager
│   │   └── exception/          BizException、DaoException
│   ├── main/resources/         db.yml（本地配置，不提交）、db.example.yml
│   ├── test/java/com/minischeduler/   单元测试与集成测试（JUnit 4）
│   └── test/resources/         db.yml（指向测试库，本地配置不提交）、db.example.yml
└── README.md
```

## 快速开始

### 1. 环境准备

- 安装 JDK 25，命令行 `java -version` 能看到 25.x；
- 安装并启动 MySQL 8.0+，记住 root 密码；
- 在 IDEA 中打开本工程（`File → Open` 选择 `minischeduler` 目录）。

### 2. 初始化数据库

在工程根目录执行（`mysql` 不在 PATH 时用完整路径，如 `C:\Program Files\MySQL\MySQL Server 8.0\bin\mysql.exe`）：

```bash
mysql -u root -p --default-character-set=utf8mb4 < sql/schema.sql
```

脚本会创建数据库 `minischeduler`、全部业务表，并预置管理员账号 `admin / admin123` 及示例任务。首次登录后请修改默认密码。

### 2.1 初始化测试库（运行集成测试前执行一次）

集成测试连接独立测试库 `minischeduler_test`，与正式库隔离，测试会清空其中的数据，**不会影响正式库**。在工程根目录执行：

```bash
mysql -u root -p --default-character-set=utf8mb4 < sql/init_test_db.sql
```

再把 `src/test/resources/db.example.yml` 复制为 `src/test/resources/db.yml`，把 `password` 改成你本机 MySQL 的密码（该文件同样已被 `.gitignore` 忽略）。

### 3. 配置数据库连接

把 `src/main/resources/db.example.yml` 复制为 `src/main/resources/db.yml`，填入本机信息：

```yaml
database:
  url: "jdbc:mysql://localhost:3306/minischeduler?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=Asia/Shanghai&characterEncoding=utf8"
  username: "root"
  password: "你的数据库密码"

server:
  port: 9000
```

`db.yml` 已被 `.gitignore` 忽略，**不要提交到仓库**；对外只保留 `db.example.yml`。密码建议保留双引号，避免其中的 `#`、`:` 等字符被 YAML 误解析。

### 4. 在 IDEA 中设置工程

- `File → Project Structure → Project`：SDK 选 25，Language Level 选 25；
- `Project Structure → Libraries`：点 `+` → `Java`，选中 `lib/` 目录（四个 jar）→ 确认添加到模块依赖；
- 右侧 Project 面板中标记目录类型：
  - `src/main/java` → Mark Directory as → **Sources Root**
  - `src/main/resources` → Mark Directory as → **Resources Root**
  - `src/test/java` → Mark Directory as → **Test Sources Root**
  - `src/test/resources` → Mark Directory as → **Test Resources Root**（让测试优先读到指向 `minischeduler_test` 的 `db.yml`）

### 5. 启动

1. 运行 `com.minischeduler.server.ServerMain`，控制台出现监听端口 `9000` 的提示；
2. 运行 `com.minischeduler.client.ClientMain`，连接 `127.0.0.1:9000`；
3. Windows 控制台若中文乱码：在客户端运行配置的 VM options 加
   `-Dstdout.encoding=UTF-8 -Dstderr.encoding=UTF-8`，或先在终端执行 `chcp 65001`。

### 6. 控制台示例

```text
> login
请输入用户名（直接回车取消）: admin
请输入密码（直接回车取消）: admin123
OK 欢迎 admin（管理员）
> task add --name 每日备份 --type SHELL --cmd "echo backup done" --schedule "DAILY 02:30" --timeout 30 --retry 2 --tag backup
OK 任务#1 已创建，下次执行 2026-12-21 02:30:00
> task list
#1  每日备份  [SHELL]
  调度  DAILY 02:30
  状态  启用
  下次  2026-12-21 02:30:00
  失败  -
> task run 1
OK 已手动触发，执行记录 #12
> run list 1
#12  SUCCESS
  来源  MANUAL
  尝试  第 1 次
  开始  2026-12-21 02:30:00
  耗时  120ms
> run show 12
输出：backup done
```

说明：`login` / `register` 可以不带参数按提示输入，也兼容一行写法 `login admin admin123`；`help`、`task list`、`run list`、`task get`、`run show`、`tag list` 均为无边框卡片式排版。账号规则宽松：用户名和密码不限制字符种类（纯数字、字母、中文、符号均可），用户名 1~32 个字符、密码 1~128 位。

界面显示：采用**无边框卡片式排版**，不依赖控制台字体。每行字段的标签统一为 2 个中文字（`类型`、`调度`、`状态`…），值从完全相同的字符位置开始，因此在 IDEA 默认字体、cmd、Windows Terminal 下都能整齐显示；`help` 与 `tag list` 的第一列只用纯 ASCII（命令名、选项名、`#id`），按字符数补齐，第二列起始位置严格一致。长文本按显示宽度（中文算 2）折行并缩进对齐。状态（成功绿 / 失败红 / 超时黄 / 运行中青 / 跳过灰）、标签、错误提示等使用 ANSI 颜色；若控制台不显示颜色或出现乱码，可加 JVM 参数 `-Dminischeduler.color=false` 或设置环境变量 `NO_COLOR=1` 关闭颜色。

（命令的完整格式、参数与错误码见《MiniScheduler 接口与开发规格说明书 v2.1》第 6 章。）

## 任务类型说明

| 类型 | 作用 | 备注 |
|---|---|---|
| `SHELL` | 在服务端所在机器执行系统命令 | 跨平台处理 `cmd /c` / `sh -c`，读子进程输出时 Windows 用 GBK |
| `HTTP` | 向指定 URL 发送请求，2xx 视为成功 | 使用 JDK 自带 `java.net.http.HttpClient`，支持 `URL` 与 `METHOD\|URL\|BODY` 两种写法，阻塞发送可被中断 |
| `BUILTIN` | 内置演示任务：`PRINT:文本`、`SLEEP:毫秒`、`FAIL:文本` | 不依赖操作系统，用于稳定复现成功 / 超时 / 失败场景 |

## 测试

- 测试类位于 `src/test/java`，类名以 `Test` 结尾，使用 JUnit 4 注解 `@Test`，在 IDEA 中直接右键运行测试类或单个测试方法；
- 单元测试不连接数据库；集成测试连接独立测试库 `minischeduler_test`，每个测试前由 `BaseJdbcTest` 校验库名并清空 7 张表；如果误连正式库 `minischeduler`，测试会直接抛异常拒绝执行；
- 已完成的测试（19 个测试类，126 个测试方法）：
  - 单元测试：`PasswordUtilTest`（UT11）、`PermissionTest`（UT04）、`CronExpressionTest`（UT01）、`ScheduleTest`（UT02）、`RetryPolicyTest`（UT03）、`DependencyCheckerTest`（UT06）、`ExecutorTest`（UT10）、`ProtocolCodecTest`（UT05）、`CardRendererTest`（客户端卡片渲染）
  - 集成测试：`UserDaoTest`（IT01）、`TaskDaoTest`（IT02）、`TagDaoTest`（IT03）、`DependencyDaoTest`（IT05）、`TaskRunDaoTest`（IT06）、`NotificationDaoTest`（IT07）、`TaskServiceTest`（IT04）、`ExecutionServiceTest`（IT08）、`SchedulerServiceTest`（IT09）、`SocketEndToEndTest`（IT10）
- 告警阈值/静默期（UT07）、任务表单校验（UT09）与并发防重等规则分别在 `ExecutionServiceTest`、`TaskServiceTest`、`SocketEndToEndTest` 中结合真实数据库验证；
- 测试覆盖：调度时间计算（含 Cron 边界）、重试策略、依赖环检测、协议编解码、超时中断、权限校验、事务与级联删除、执行重试与告警抑制、调度扫描、Socket 端到端流程。

## 安全说明

`SHELL` 类型任务的本质是在服务端机器上执行任意命令，远程命令执行属于高风险能力。本项目定位为本机 / 可信环境的课程设计与个人工具，**上线前必须**增加严格鉴权、命令白名单或容器沙箱，或关闭 `SHELL` 类型仅保留 `HTTP` / 容器类任务。密码只保存加盐哈希，数据库账号密码只放本地 `db.yml`，不提交仓库。

## 设计文档

- 《MiniScheduler 接口与开发规格说明书 v2.1》：功能规格、数据库设计、类与接口设计、Socket 协议、测试规划、两周排期与编码规范

## 开发进度

- [x] 工程骨架、`lib/` 驱动与测试 jar、`.gitignore`、README
- [x] `sql/schema.sql`（7 张表 + 管理员与示例数据）
- [x] 模型类与枚举、`DbUtil`（`db.yml` + SnakeYAML）、`PasswordUtil`、异常体系
- [x] DAO 接口与 JDBC 实现（`dao` 6 个接口 + `dao.jdbc` 6 个实现类，已连库验证）
- [x] DAO 集成测试（IT01/IT02/IT03/IT05/IT06/IT07）与 UT04、UT11 单元测试
- [x] `Schedule` 体系与 Cron 计算 + 单元测试（UT01、UT02）
- [x] `TaskExecutor` 体系、`RetryPolicy`、`NotifyChannel`、`ThreadPoolManager`、`DependencyChecker` + 单元测试（UT03、UT06、UT10）
- [x] Service 实现层：账号权限、任务 CRUD、状态流转、依赖 DAG、告警抑制
- [x] 执行服务：超时中断、队列拒绝、并发防重、失败重试与依赖触发
- [x] Socket 服务端、协议编解码、控制台客户端
- [x] 其余集成测试（Service / 调度 / 执行 / Socket）
- [ ] 缺陷记录与复测
- [ ] 课程设计报告与配图

## 许可

本项目为课程学习作品，未指定开源许可证；如需转载请注明出处。
