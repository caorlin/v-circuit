-- 在 v_circuit_v2.sql 建表并创建 admin 账号后执行。
USE `v_circuit_v2`;
SET NAMES utf8mb4;

INSERT INTO `project` (`name`, `creator_id`, `status`)
SELECT '默认项目', u.`id`, 'active'
FROM `sys_user` AS u
WHERE u.`username` = 'admin'
  AND u.`is_delete` = 0
  AND NOT EXISTS (
      SELECT 1 FROM `project` AS p WHERE p.`name` = '默认项目'
  );

-- 返回项目 ID，供 init_standard_config.sql 使用。
SELECT `id` AS `project_id`, `name`, `creator_id`, `status`, `is_delete`
FROM `project`
WHERE `name` = '默认项目';
