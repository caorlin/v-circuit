-- ============================================================================
-- 电路图拆分功能 · 增量脚本（M0/M1）
-- 适用：v-circuit v2.0.0 分支；执行前请先 SHOW CREATE TABLE 核对线上真实结构
--       （sql/v_circuit.sql 是旧稿，与实体/线上库不一致，勿照它写 ALTER）
-- @author zyj  @date 2026/9/23
-- ============================================================================

-- ---------- 1. circuit_diagram 增两列两索引（拆分追溯/整批回滚） ----------
-- ⚠ 执行前核对：`SHOW CREATE TABLE circuit_diagram;`
--   开发库 v_circuit_v2 当前已存在 `source_diagram_id` / `split_group` 两列与
--   `idx_source_diagram_id` / `idx_split_group` 两索引 —— 若线上/目标库也已存在，
--   本节 ALTER 会报「Duplicate column/key」，请先确认现状再决定是否执行。
ALTER TABLE `circuit_diagram`
  ADD COLUMN `source_diagram_id` bigint NULL COMMENT '拆分来源图ID（为空表示非拆分产物）' AFTER `vehicle_model_id`,
  ADD COLUMN `split_group` varchar(64) NULL COMMENT '同批拆分标识（UUID，整批追溯/回滚）' AFTER `source_diagram_id`,
  ADD KEY `idx_source_diagram_id` (`source_diagram_id`),
  ADD KEY `idx_split_group` (`split_group`);

-- 回滚（如需）：
-- ALTER TABLE `circuit_diagram`
--   DROP KEY `idx_split_group`, DROP KEY `idx_source_diagram_id`,
--   DROP COLUMN `split_group`, DROP COLUMN `source_diagram_id`;

-- ---------- 2. 三张标准表沉淀（新建库补齐；已存在则跳过） ----------
-- 以下三份 DDL 已用 `SHOW CREATE TABLE` 在开发库 `v_circuit_v2` 核对过真实结构
-- （2026/9/23，root@127.0.0.1:3306），逐字与线上一致，勿再照实体字段推断。

-- circuit_standard_shape_style：项目形状样式覆盖表（一行 = 一个形状的样式差异）
CREATE TABLE IF NOT EXISTS `circuit_standard_shape_style` (
  `id` bigint NOT NULL COMMENT '主键',
  `project_id` bigint NOT NULL COMMENT '所属项目ID（软关联 project.id）',
  `shape_key` varchar(50) NOT NULL COMMENT '形状类型键：circuit-component/circuit-power-box/circuit-component-incomplete/fuse_box/circuit-ground/circuit-terminal/circuit-twisted/circuit-power',
  `tokens` json NOT NULL COMMENT '样式覆盖，仅存与默认不同的字段：{fill,stroke,strokeWidth,rx,fontColor,fontSize,fontWeight}',
  `create_time` datetime NOT NULL DEFAULT (now()) COMMENT '创建时间',
  `update_time` datetime NOT NULL DEFAULT (now()) ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  `is_delete` tinyint NOT NULL DEFAULT '0' COMMENT '逻辑删除：0-未删除，1-已删除',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_project_shape` (`project_id`,`shape_key`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='项目形状样式覆盖表（一行 = 一个形状的样式差异）';

-- circuit_standard_fuse_color：项目熔丝色覆盖表（一行 = 一个熔丝类型的色值）
CREATE TABLE IF NOT EXISTS `circuit_standard_fuse_color` (
  `id` bigint NOT NULL COMMENT '主键',
  `project_id` bigint NOT NULL COMMENT '所属项目ID',
  `fuse_key` varchar(50) NOT NULL COMMENT '熔丝类型键：fuse_5a/fuse_7_5a/fuse_10a/fuse_15a/fuse_20a/fuse_25a/fuse_30a/fuse_40a/fuse_large',
  `color` varchar(20) NOT NULL COMMENT 'CSS 色值，如 #CC0000',
  `create_time` datetime NOT NULL DEFAULT (now()) COMMENT '创建时间',
  `update_time` datetime NOT NULL DEFAULT (now()) ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  `is_delete` tinyint NOT NULL DEFAULT '0' COMMENT '逻辑删除：0-未删除，1-已删除',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_project_fuse` (`project_id`,`fuse_key`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='项目熔丝色覆盖表（一行 = 一个熔丝类型的色值）';

-- circuit_standard_symbol_geometry：项目符号几何覆盖表（一行 = 一个符号的重绘几何）
CREATE TABLE IF NOT EXISTS `circuit_standard_symbol_geometry` (
  `id` bigint NOT NULL COMMENT '主键',
  `project_id` bigint NOT NULL COMMENT '所属项目ID',
  `symbol_key` varchar(50) NOT NULL COMMENT '符号登记键：circuit-component/circuit-power-box/circuit-component-incomplete/circuit-ground/circuit-terminal/circuit-twisted/circuit-relay/fuse',
  `geometry` json NOT NULL COMMENT '重绘几何 SymbolGeometry：{viewBox:{width,height},elements:[{tag,attrs,text?}]}，口径同前端 parseSymbolGeometry 白名单',
  `source` varchar(20) NULL COMMENT '几何来源：ai / svg-import / manual（仅审计用，为空表示历史数据未记来源）',
  `create_time` datetime NOT NULL DEFAULT (now()) COMMENT '创建时间',
  `update_time` datetime NOT NULL DEFAULT (now()) ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  `is_delete` tinyint NOT NULL DEFAULT '0' COMMENT '逻辑删除：0-未删除，1-已删除',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_project_symbol` (`project_id`,`symbol_key`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='项目符号几何覆盖表（一行 = 一个符号的重绘几何）';

-- ---------- 3. 样式键迁移（改名 circuit-harness -> circuit-power） ----------
-- ⚠ 执行前先查受影响行数并备份：
--    SELECT project_id, id, shape_key FROM circuit_standard_shape_style WHERE shape_key='circuit-harness';
-- ⚠ 若同项目已存在 circuit-power 行（改名期手工配过），二者会撞唯一约束 uk_project_shape
--    -> 需先人工裁决保留哪一行，**不由程序自动合并**。
-- ⚠ 本脚本只沉淀语句，不在任何环境自动执行（不接 Flyway / 不做运行时迁移）。
UPDATE `circuit_standard_shape_style` SET `shape_key` = 'circuit-power' WHERE `shape_key` = 'circuit-harness';

-- 可选：同步列注释里的旧名（不影响功能，按需执行）
-- ALTER TABLE `circuit_standard_shape_style`
--   MODIFY COLUMN `shape_key` varchar(50) NOT NULL COMMENT '形状类型键：circuit-component/circuit-power-box/circuit-component-incomplete/fuse_box/circuit-ground/circuit-terminal/circuit-twisted/circuit-power';

-- ---------- 4. circuit_split_plan_audit（M3 AI 计划审计，逐字照设计方案 §6.2） ----------
-- 只沉淀语句，不在任何环境自动执行（本项目惯例：不接 Flyway / 不做运行时迁移）。
CREATE TABLE circuit_split_plan_audit (
  id                bigint       NOT NULL COMMENT '主键（雪花）',
  project_id        bigint       NOT NULL COMMENT '项目ID',
  source_diagram_id bigint       NOT NULL COMMENT '源电路图ID',
  strategy          varchar(32)  NOT NULL COMMENT 'planner：ai / deterministic',
  digest_hash       varchar(64)  NULL     COMMENT '语义摘要 SHA-256（复现用）',
  plan_json         json         NULL     COMMENT 'AI 原始计划 JSON',
  resolved_json     json         NULL     COMMENT '种子展开后的计划（apply 输入）',
  gate_report       json         NULL     COMMENT '闸门报告（每轮违规项数）',
  model             varchar(128) NULL     COMMENT '模型标识',
  degraded          tinyint(1)   NOT NULL DEFAULT 0 COMMENT '是否降级回落',
  created_by        bigint       NULL     COMMENT '创建人',
  create_time       datetime     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  PRIMARY KEY (id),
  KEY idx_source_diagram_id (source_diagram_id)
) COMMENT '电路图拆分计划审计表';

-- ---------- 5. circuit_standard_symbol_geometry 增 source 列（符号几何来源审计） ----------
-- ⚠ 与实体 `SymbolGeometry.source` 配套，**不执行本节会导致读/写该表全部报
--   「Unknown column 'source'」**（MyBatis-Plus 按实体生成列清单，SELECT 也会带上它）。
--   已核对开发库 v_circuit_v2：2026/9/28 时该表**尚无此列**，必须执行。
-- 执行前核对：`SHOW COLUMNS FROM circuit_standard_symbol_geometry;`
ALTER TABLE `circuit_standard_symbol_geometry`
  ADD COLUMN `source` varchar(20) NULL COMMENT '几何来源：ai / svg-import / manual（仅审计用，为空表示历史数据未记来源）'
  AFTER `geometry`;

-- 回滚（如需）：
-- ALTER TABLE `circuit_standard_symbol_geometry` DROP COLUMN `source`;
