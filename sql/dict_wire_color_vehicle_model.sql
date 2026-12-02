-- ============================================================
-- 线色字典按车型隔离 · 增量脚本
-- 适用：v-circuit v2.0.0 分支；执行前请先 SHOW CREATE TABLE 核对线上真实结构
--
-- 设计口径：
--   1. vehicle_model_id = 0 表示「通用模板」：存量数据全部归 0，改造后行为与改造前一致；
--   2. 车型行（vehicle_model_id > 0）按 color_code / alias 覆盖通用模板，未覆盖的自动继承；
--   3. 解析优先级：车型字典 → 通用模板 → 代码内置兜底表（WireStyleResolver.COLOR_TABLE）；
--   4. 唯一键改为 (vehicle_model_id, color_code) / (vehicle_model_id, alias)，
--      同一车型内唯一；不同车型可以同名不同义；
--   5. 沿用项目惯例：软关联（不建外键）、物理唯一键 + is_delete 逻辑删除。
--
-- 幂等性：ALTER 不幂等，执行前务必先跑第 0 节核对；重复执行会报 Duplicate column/key。
--
-- @author zyj  @date 2026/11/10
-- ============================================================

-- ---------- 0. 执行前核对 ----------
SHOW CREATE TABLE `dict_wire_color`;
SHOW CREATE TABLE `dict_wire_color_alias`;

SELECT TABLE_NAME, INDEX_NAME, COLUMN_NAME, NON_UNIQUE, SEQ_IN_INDEX
FROM information_schema.STATISTICS
WHERE TABLE_SCHEMA = DATABASE()
  AND TABLE_NAME IN ('dict_wire_color', 'dict_wire_color_alias')
ORDER BY TABLE_NAME, INDEX_NAME, SEQ_IN_INDEX;
-- 预期：dict_wire_color 有 uk_color_code(color_code)，dict_wire_color_alias 有 uk_alias(alias)。
-- 若任一表已存在 vehicle_model_id 列，说明本脚本执行过，勿重复执行。

-- ---------- 1. 基色表：加车型维度 + 唯一键改「车型内唯一」 ----------
ALTER TABLE `dict_wire_color`
  ADD COLUMN `vehicle_model_id` bigint NOT NULL DEFAULT 0
      COMMENT '所属车型ID（0=通用模板；软关联 vehicle_model.id，无外键）' AFTER `id`,
  MODIFY COLUMN `color_code` varchar(20) NOT NULL
      COMMENT '色码，如 r/y/sb，同一车型内唯一',
  DROP INDEX `uk_color_code`,
  ADD UNIQUE KEY `uk_model_color` (`vehicle_model_id`, `color_code`);
-- 说明：uk_model_color 的最左前缀就是 vehicle_model_id，
--       「按车型查列表」不需要再单独建 idx_vehicle_model_id。

-- ---------- 2. 别名表：加车型维度 + 唯一键改「车型内唯一」 ----------
ALTER TABLE `dict_wire_color_alias`
  ADD COLUMN `vehicle_model_id` bigint NOT NULL DEFAULT 0
      COMMENT '所属车型ID（0=通用模板；软关联 vehicle_model.id，无外键）' AFTER `id`,
  MODIFY COLUMN `alias` varchar(50) NOT NULL
      COMMENT '归一化后的别名（同一车型内唯一）',
  MODIFY COLUMN `color_code` varchar(20) NOT NULL
      COMMENT '指向基色色码（软关联，无外键；目标可在本车型或通用模板中）',
  DROP INDEX `uk_alias`,
  ADD UNIQUE KEY `uk_model_alias` (`vehicle_model_id`, `alias`);

-- ---------- 3. 存量数据 ----------
-- ADD COLUMN ... DEFAULT 0 已把存量行全部回填为「通用模板」，无需 UPDATE。
-- 校验：预期 13 个基色 / 78 个别名，全部落在 0。
SELECT `vehicle_model_id`, COUNT(*) AS cnt FROM `dict_wire_color`       GROUP BY `vehicle_model_id`;
SELECT `vehicle_model_id`, COUNT(*) AS cnt FROM `dict_wire_color_alias` GROUP BY `vehicle_model_id`;

-- ---------- 4. 可选：严格模式 / 新车型初始化（把通用模板整份复制给指定车型） ----------
-- 只跑一次，重复执行会撞 uk_model_color / uk_model_alias。
-- 生产建议改走后台 copy 接口（雪花 ID，与现有主键策略一致）；这里用 UUID_SHORT() 仅作一次性兜底。
-- SET @model_id = 1234567890;  -- 改成目标车型 id
--
-- INSERT INTO `dict_wire_color`
--   (`id`, `vehicle_model_id`, `color_code`, `name_zh`, `css_hex`, `sort_no`, `enabled`, `remark`,
--    `create_time`, `update_time`, `is_delete`)
-- SELECT UUID_SHORT(), @model_id, `color_code`, `name_zh`, `css_hex`, `sort_no`, `enabled`, `remark`,
--        NOW(), NOW(), 0
-- FROM `dict_wire_color` WHERE `vehicle_model_id` = 0 AND `is_delete` = 0;
--
-- INSERT INTO `dict_wire_color_alias`
--   (`id`, `vehicle_model_id`, `alias`, `color_code`, `source`, `remark`,
--    `create_time`, `update_time`, `is_delete`)
-- SELECT UUID_SHORT(), @model_id, `alias`, `color_code`, `source`, `remark`,
--        NOW(), NOW(), 0
-- FROM `dict_wire_color_alias` WHERE `vehicle_model_id` = 0 AND `is_delete` = 0;

-- ---------- 5. 回滚（如有需要） ----------
-- ⚠ 回滚会丢失全部车型差异配置，执行前先备份两张表。
-- 5.1 先删车型行（否则恢复全局唯一键会撞重复值）：
-- DELETE FROM `dict_wire_color_alias` WHERE `vehicle_model_id` <> 0;
-- DELETE FROM `dict_wire_color`       WHERE `vehicle_model_id` <> 0;
-- 5.2 再恢复表结构：
-- ALTER TABLE `dict_wire_color`
--   DROP INDEX `uk_model_color`,
--   ADD UNIQUE KEY `uk_color_code` (`color_code`),
--   MODIFY COLUMN `color_code` varchar(20) NOT NULL COMMENT '色码，如 r/y/sb，全局唯一',
--   DROP COLUMN `vehicle_model_id`;
-- ALTER TABLE `dict_wire_color_alias`
--   DROP INDEX `uk_model_alias`,
--   ADD UNIQUE KEY `uk_alias` (`alias`),
--   MODIFY COLUMN `alias` varchar(50) NOT NULL COMMENT '归一化后的别名（唯一）',
--   DROP COLUMN `vehicle_model_id`;

-- ---------- 6. 已知陷阱 ----------
-- 1) MP 3.5.16 的逻辑删除只对内置方法生效，注解/自定义 SQL 不会被改写；
--    被逻辑删过的行仍占用 uk_model_color / uk_model_alias。
--    再新增同码会报 Duplicate entry —— 追加前先物理清理残留行，或 update 把 is_delete 置 0 复活。
--    同款问题改造前已存在于 uk_color_code / uk_alias，本次沿用同一口径，不额外引入。
-- 2) 别名没有「屏蔽」语义：车型只能新增同名别名指向其他色码，
--    无法单独关掉通用模板里的某个别名。若业务需要，后续给别名表加 enabled 标记。
-- 3) 存量 circuit_wires.wire_color_code / wire_color_status 是旧全局字典下的解析快照，
--    改造后需按车型执行 reparse（见《线色配置按车型改造-同步清单》第 6 节）。
-- 4) 已生成的 circuit_diagram.diagram_json 里存的是出图当时的 CSS 与标签，
--    改字典不会自动改旧图，需要重新出图才生效。
