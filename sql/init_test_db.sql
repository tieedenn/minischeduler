-- =====================================================================
-- MiniScheduler 集成测试库初始化脚本
-- 目标数据库：minischeduler_test（与正式库 minischeduler 隔离，测试可随意清表）
-- 表结构与 sql/schema.sql 保持一致；测试类会在 @Before 中清空数据，因此不预置 admin 与示例任务。
--
-- 执行方式（在项目根目录下）：
--   mysql -u root -p --default-character-set=utf8mb4 -e "source sql/init_test_db.sql"
-- =====================================================================

CREATE DATABASE IF NOT EXISTS minischeduler_test
  DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;
USE minischeduler_test;

-- 1. 用户表
CREATE TABLE IF NOT EXISTS t_user (
  id            BIGINT       PRIMARY KEY AUTO_INCREMENT,
  username      VARCHAR(32)  NOT NULL,
  password_hash CHAR(64)     NOT NULL,
  salt          CHAR(32)     NOT NULL,
  role          VARCHAR(16)  NOT NULL DEFAULT 'DEVELOPER',
  created_at    DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  UNIQUE KEY uk_user_username (username)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- 2. 任务表
CREATE TABLE IF NOT EXISTS t_task (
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

-- 3. 执行记录表
CREATE TABLE IF NOT EXISTS t_task_run (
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
CREATE TABLE IF NOT EXISTS t_tag (
  id         BIGINT      PRIMARY KEY AUTO_INCREMENT,
  name       VARCHAR(32) NOT NULL,
  created_at DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
  UNIQUE KEY uk_tag_name (name)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- 5. 任务-标签 关联表
CREATE TABLE IF NOT EXISTS t_task_tag (
  task_id BIGINT NOT NULL,
  tag_id  BIGINT NOT NULL,
  PRIMARY KEY (task_id, tag_id),
  CONSTRAINT fk_tt_task FOREIGN KEY (task_id) REFERENCES t_task (id) ON DELETE CASCADE,
  CONSTRAINT fk_tt_tag  FOREIGN KEY (tag_id)  REFERENCES t_tag (id)  ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- 6. 任务-前置任务 依赖表
CREATE TABLE IF NOT EXISTS t_task_dependency (
  task_id             BIGINT NOT NULL,
  depends_on_task_id  BIGINT NOT NULL,
  PRIMARY KEY (task_id, depends_on_task_id),
  KEY idx_dep_on (depends_on_task_id),
  CONSTRAINT fk_dep_task FOREIGN KEY (task_id)            REFERENCES t_task (id) ON DELETE CASCADE,
  CONSTRAINT fk_dep_pre  FOREIGN KEY (depends_on_task_id) REFERENCES t_task (id) ON DELETE CASCADE,
  CONSTRAINT chk_dep_not_self CHECK (task_id <> depends_on_task_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- 7. 通知表
CREATE TABLE IF NOT EXISTS t_notification (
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
