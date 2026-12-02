-- PDF 原理图针脚定义提取结果表，适用于 MySQL 8。
-- 在目标业务数据库中执行，主键由应用按雪花算法生成。
-- 每条记录对应一条提取结果，允许保留跨页重复和冲突定义。
-- 保存时由应用在事务内替换同一来源 PDF、本次查询节点的结果。
-- 项目和车型从来源 PDF 元数据取得，节点编号统一大写并去掉首尾空格。
-- 针脚号按字符串保存，保留前导零、字母和连字符。

CREATE TABLE IF NOT EXISTS `circuit_node_pin_function` (
  `id` bigint NOT NULL COMMENT '主键ID（应用生成）',
  `project_id` bigint NOT NULL COMMENT '所属项目ID',
  `vehicle_model_id` bigint NOT NULL COMMENT '所属车型ID',
  `file_metadata_id` bigint DEFAULT NULL COMMENT '来源PDF，关联cirucit_file_metadata.id；手动录入为空',
  `node_code` varchar(100) NOT NULL COMMENT '节点图纸编号，如D1210B',
  `pin_number` varchar(50) DEFAULT NULL COMMENT '针脚号，如01、H1、1-2；未识别时为空',
  `component_name` varchar(255) NOT NULL DEFAULT '' COMMENT '器件名称，保留连接器名称后缀',
  `definition` text COMMENT '针脚功能定义，未识别时为空',
  `page_number` int DEFAULT NULL COMMENT 'PDF页码，从1开始；未找到节点时为空',
  `status` varchar(32) NOT NULL COMMENT '识别状态：已找到、定义冲突，待复核、未识别针脚定义、仅找到跨页引用、未找到节点',
  `creator_id` bigint NOT NULL COMMENT '创建人用户ID',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  `is_delete` tinyint NOT NULL DEFAULT '0' COMMENT '逻辑删除：0有效，1已删除',
  PRIMARY KEY (`id`),
  KEY `idx_pin_lookup` (`project_id`, `vehicle_model_id`, `node_code`, `pin_number`),
  KEY `idx_file_node` (`file_metadata_id`, `node_code`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='原理图节点针脚功能提取结果表';
