-- =====================================================================
-- MiniScheduler 轻量定时任务调度中心 —— 建表脚本
-- 目标数据库：MySQL 8.0+（本机 MySQL 26.7 可直接执行）
-- 内容：创建 minischeduler 库、7 张表、预置管理员 admin / admin123、2 条示例任务
--
-- 执行方式（PowerShell，在项目根目录下）：
--   mysql -u root -p --default-character-set=utf8mb4 -e "source sql/schema.sql"
-- =====================================================================

CREATE DATABASE IF NOT EXISTS minischeduler
  DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;
USE minischeduler;

-- 1. 用户表：ADMIN 只能由本脚本预置，注册入口只产生 DEVELOPER
CREATE TABLE t_user (
  id            BIGINT       PRIMARY KEY AUTO_INCREMENT,
  username      VARCHAR(32)  NOT NULL,
  password_hash CHAR(64)     NOT NULL,
  salt          CHAR(32)     NOT NULL,
  role          VARCHAR(16)  NOT NULL DEFAULT 'DEVELOPER',

  created_at    DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  UNIQUE KEY uk_user_username (username)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- 2. 任务表：一个用户 N 个任务；运行时状态（next_run_time / consecutive_fails / last_alert_time）由服务维护
CREATE TABLE t_task (
  id                 BIGINT        PRIMARY KEY AUTO_INCREMENT,
  user_id            BIGINT        NOT NULL,
  name               VARCHAR(64)   NOT NULL,
  task_type          VARCHAR(16)   NOT NULL,
  params             VARCHAR(1024) NOT NULL,
  trigger_mode       VARCHAR(16)   NOT NULL DEFAULT 'SCHEDULE',
  schedule_type      VARCHAR(16)   NULL,
  schedule_expr      VARCHAR(64)   NULL,
  priority           VARCHAR(8)    NOT NULL DEFAULT 'NORMAL',
  timeout_sec        INT           NOT NULL DEFAULT 30,
  retry_limit        INT           NOT NULL DEFAULT 0,
  retry_interval_sec INT           NOT NULL DEFAULT 5,
  retry_backoff      TINYINT(1)    NOT NULL DEFAULT 1,
  alert_after_fails  INT           NOT NULL DEFAULT 1,
  alert_silence_sec  INT           NOT NULL DEFAULT 300,
  enabled            TINYINT(1)    NOT NULL DEFAULT 1,
  next_run_time      DATETIME      NULL,
  consecutive_fails  INT           NOT NULL DEFAULT 0,
  last_alert_time    DATETIME      NULL,
  created_at         DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at         DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  UNIQUE KEY uk_task_user_name (user_id, name),
  KEY idx_task_due (enabled, trigger_mode, next_run_time),
  CONSTRAINT fk_task_user FOREIGN KEY (user_id) REFERENCES t_user (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- 3. 执行记录表：一个任务 N 条执行记录；删任务时级联删除
CREATE TABLE t_task_run (
  id             BIGINT        PRIMARY KEY AUTO_INCREMENT,
  task_id        BIGINT        NOT NULL,
  trigger_source VARCHAR(16)   NOT NULL,
  status         VARCHAR(16)   NOT NULL,
  attempt_no     INT           NOT NULL DEFAULT 1,
  skip_reason    VARCHAR(32)   NULL,
  start_time     DATETIME      NULL,
  end_time       DATETIME      NULL,
  duration_ms    INT           NULL,
  exit_code      INT           NULL,
  output         VARCHAR(2000) NULL,
  error_msg      VARCHAR(500)  NULL,
  created_at     DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP,
  KEY idx_run_task (task_id, id),
  CONSTRAINT fk_run_task FOREIGN KEY (task_id) REFERENCES t_task (id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- 4. 标签表
CREATE TABLE t_tag (
  id         BIGINT      PRIMARY KEY AUTO_INCREMENT,
  name       VARCHAR(32) NOT NULL,
  created_at DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
  UNIQUE KEY uk_tag_name (name)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- 5. 任务-标签 关联表（N:M，复合主键）
CREATE TABLE t_task_tag (
  task_id BIGINT NOT NULL,
  tag_id  BIGINT NOT NULL,
  PRIMARY KEY (task_id, tag_id),
  CONSTRAINT fk_tt_task FOREIGN KEY (task_id) REFERENCES t_task (id) ON DELETE CASCADE,
  CONSTRAINT fk_tt_tag  FOREIGN KEY (tag_id)  REFERENCES t_tag (id)  ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- 6. 任务-前置任务 依赖表（自关联 N:M，复合主键；不能依赖自己）
CREATE TABLE t_task_dependency (
  task_id             BIGINT NOT NULL,
  depends_on_task_id  BIGINT NOT NULL,
  PRIMARY KEY (task_id, depends_on_task_id),
  KEY idx_dep_on (depends_on_task_id),
  CONSTRAINT fk_dep_task FOREIGN KEY (task_id)            REFERENCES t_task (id) ON DELETE CASCADE,
  CONSTRAINT fk_dep_pre  FOREIGN KEY (depends_on_task_id) REFERENCES t_task (id) ON DELETE CASCADE,
  CONSTRAINT chk_dep_not_self CHECK (task_id <> depends_on_task_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- 7. 通知表：失败告警记录
CREATE TABLE t_notification (
  id         BIGINT       PRIMARY KEY AUTO_INCREMENT,
  user_id    BIGINT       NOT NULL,
  task_id    BIGINT       NOT NULL,
  run_id     BIGINT       NULL,
  channel    VARCHAR(16)  NOT NULL,
  content    VARCHAR(500) NOT NULL,
  status     VARCHAR(16)  NOT NULL,
  created_at DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  KEY idx_notify_user (user_id, id),
  CONSTRAINT fk_notify_user FOREIGN KEY (user_id) REFERENCES t_user (id) ON DELETE CASCADE,
  CONSTRAINT fk_notify_task FOREIGN KEY (task_id) REFERENCES t_task (id) ON DELETE CASCADE,
  CONSTRAINT fk_notify_run  FOREIGN KEY (run_id)  REFERENCES t_task_run (id) ON DELETE SET NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- 预置管理员：admin / admin123（算法：SHA-256(saltHex + 明文)）
INSERT INTO t_user (username, password_hash, salt, role)
VALUES ('admin', '0212b518b03b50cc62a0dadc9e897f48190e21e0af3ba93665b4b0085885e265', 'a1b2c3d4e5f60718293a4b5c6d7e8f90', 'ADMIN');

-- 示例任务（无敏感信息，next_run_time 留空，服务端启动恢复时自动计算）
INSERT INTO t_task (user_id, name, task_type, params, trigger_mode, schedule_type, schedule_expr,
                    priority, timeout_sec, retry_limit, retry_interval_sec, enabled)
VALUES (1, '示例-打印心跳', 'BUILTIN', 'PRINT:hello minischeduler', 'SCHEDULE', 'FIXED_RATE', '30',
        'NORMAL', 10, 1, 3, 1),
       (1, '示例-演示超时', 'BUILTIN', 'SLEEP:5000', 'SCHEDULE', 'DAILY', '03:00',
        'LOW', 2, 0, 1, 1);
