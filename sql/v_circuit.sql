-- --------------------------------------------------------
-- 主机:                           127.0.0.1
-- 服务器版本:                        8.4.9 - MySQL Community Server - GPL
-- 服务器操作系统:                      Win64
-- HeidiSQL 版本:                  12.21.0.7344
-- --------------------------------------------------------

/*!40101 SET @OLD_CHARACTER_SET_CLIENT=@@CHARACTER_SET_CLIENT */;
/*!40101 SET NAMES utf8 */;
/*!50503 SET NAMES utf8mb4 */;
/*!40103 SET @OLD_TIME_ZONE=@@TIME_ZONE */;
/*!40103 SET TIME_ZONE='+00:00' */;
/*!40014 SET @OLD_FOREIGN_KEY_CHECKS=@@FOREIGN_KEY_CHECKS, FOREIGN_KEY_CHECKS=0 */;
/*!40101 SET @OLD_SQL_MODE=@@SQL_MODE, SQL_MODE='NO_AUTO_VALUE_ON_ZERO' */;
/*!40111 SET @OLD_SQL_NOTES=@@SQL_NOTES, SQL_NOTES=0 */;


-- 导出 v_circuit 的数据库结构
CREATE DATABASE IF NOT EXISTS `v_circuit` /*!40100 DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci */ /*!80016 DEFAULT ENCRYPTION='N' */;
USE `v_circuit`;

-- 导出  表 v_circuit.circuit_appliance_list 结构
CREATE TABLE IF NOT EXISTS `circuit_appliance_list` (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '模块ID',
  `project_id` bigint NOT NULL COMMENT '所属项目ID',
  `vehicle_model_id` bigint NOT NULL COMMENT '所属车型ID',
  `appliance_list_name` varchar(200) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL COMMENT '模块名称（如电源模块、控制模块）',
  `description` varchar(500) DEFAULT NULL COMMENT '描述',
  `creator_id` bigint NOT NULL COMMENT '创建人id',
  `create_time` datetime NOT NULL DEFAULT (now()),
  `update_time` datetime NOT NULL DEFAULT (now()) ON UPDATE CURRENT_TIMESTAMP,
  `is_delete` tinyint NOT NULL DEFAULT '0' COMMENT '逻辑删除',
  PRIMARY KEY (`id`),
  KEY `idx_project_id` (`project_id`),
  KEY `idx_vehicle_model_id` (`vehicle_model_id`) USING BTREE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='电器清单表';

-- 数据导出被取消选择。

-- 导出  表 v_circuit.circuit_appliance_list_item 结构
CREATE TABLE IF NOT EXISTS `circuit_appliance_list_item` (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '清单项ID',
  `appliance_list_id` bigint NOT NULL COMMENT '所属模块ID',
  `project_id` bigint NOT NULL COMMENT '所属项目ID（冗余加速）',
  `vehicle_model_id` bigint NOT NULL COMMENT '所属车型ID（冗余加速）',
  `drawing_no` varchar(50) DEFAULT NULL COMMENT '图纸编号',
  `number` varchar(50) DEFAULT NULL COMMENT '编号',
  `part_name` varchar(200) NOT NULL COMMENT '元件/部件名称',
  `pin_count` varchar(500) DEFAULT NULL COMMENT '针脚数量',
  `explanation` varchar(500) DEFAULT NULL COMMENT '说明',
  `remarks` varchar(500) DEFAULT NULL COMMENT '备注',
  `creator_id` bigint NOT NULL COMMENT '创建人id',
  `create_time` datetime NOT NULL DEFAULT (now()),
  `update_time` datetime NOT NULL DEFAULT (now()) ON UPDATE CURRENT_TIMESTAMP,
  `is_delete` tinyint NOT NULL DEFAULT '0',
  PRIMARY KEY (`id`),
  KEY `idx_project_id` (`project_id`),
  KEY `idx_vehicle_model_id` (`vehicle_model_id`) USING BTREE,
  KEY `idx_appliance_list_id` (`appliance_list_id`) USING BTREE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='电器清单明细表（BOM）';

-- 数据导出被取消选择。

-- 导出  表 v_circuit.circuit_diagram 结构
CREATE TABLE IF NOT EXISTS `circuit_diagram` (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '电路图结果ID',
  `file_metadata_id` bigint NOT NULL COMMENT '关联的文件元数据ID（file_item.id）',
  `project_id` bigint NOT NULL COMMENT '所属项目ID',
  `vehicle_model_id` bigint NOT NULL COMMENT '关联的车型ID（vehicle_model.id）',
  `diagram_name` varchar(200) DEFAULT NULL COMMENT '电路图名称/标题',
  `diagram_json` json NOT NULL COMMENT '电路图结果JSON数据',
  `created_by` bigint NOT NULL COMMENT '创建人用户ID',
  `create_time` datetime NOT NULL DEFAULT (now()) COMMENT '创建时间',
  `update_time` datetime NOT NULL DEFAULT (now()) ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  `is_delete` tinyint NOT NULL DEFAULT '0' COMMENT '逻辑删除：0-未删除，1-已删除',
  PRIMARY KEY (`id`),
  KEY `idx_project_id` (`project_id`),
  KEY `idx_vehicle_model_id` (`vehicle_model_id`),
  KEY `idx_created_by` (`created_by`),
  KEY `idx_file_metadata_id` (`file_metadata_id`) USING BTREE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='电路图结果表';

-- 数据导出被取消选择。

-- 导出  表 v_circuit.circuit_file 结构
CREATE TABLE IF NOT EXISTS `circuit_file` (
  `id` bigint NOT NULL COMMENT '主键id',
  `user_id` bigint NOT NULL COMMENT '上传用户id',
  `project_id` bigint NOT NULL COMMENT '项目id',
  `vehicle_model_id` bigint NOT NULL COMMENT '绑定的车型id',
  `file_name` varchar(500) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL COMMENT '文件名称',
  `file_type` varchar(50) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL COMMENT '文件类型: PDF/压缩包',
  `status` varchar(20) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL DEFAULT 'pending' COMMENT '文件状态：pending/uploading/extracting/completed/failed',
  `create_time` datetime NOT NULL DEFAULT (now()) COMMENT '创建时间',
  `update_time` datetime NOT NULL DEFAULT (now()) ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  `is_delete` tinyint NOT NULL DEFAULT (0) COMMENT '逻辑删除；0：未删除，1：删除',
  PRIMARY KEY (`id`),
  KEY `idx_user_id` (`user_id`),
  KEY `idx_vehicle_model_id` (`vehicle_model_id`),
  KEY `idx_status` (`status`) USING BTREE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='文件表';

-- 数据导出被取消选择。

-- 导出  表 v_circuit.circuit_nodes 结构
CREATE TABLE IF NOT EXISTS `circuit_nodes` (
  `id` bigint NOT NULL COMMENT '主键',
  `project_id` bigint NOT NULL COMMENT '项目ID',
  `vehicle_model_id` bigint NOT NULL COMMENT '车型ID',
  `node_name` varchar(100) NOT NULL COMMENT '节点名（from_node/to_node去重）',
  `create_time` datetime NOT NULL DEFAULT (now()) COMMENT '创建时间',
  `is_delete` tinyint NOT NULL DEFAULT '0' COMMENT '逻辑删除：0-未删除，1-已删除',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_project_vehicle_node` (`project_id`,`vehicle_model_id`,`node_name`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='节点汇总表';

-- 数据导出被取消选择。

-- 导出  表 v_circuit.circuit_wires 结构
CREATE TABLE IF NOT EXISTS `circuit_wires` (
  `id` bigint NOT NULL COMMENT '主键',
  `project_id` bigint NOT NULL COMMENT '项目ID',
  `vehicle_model_id` bigint NOT NULL COMMENT '车型ID',
  `file_id` bigint NOT NULL COMMENT '文件id',
  `file_metadata_id` bigint NOT NULL COMMENT '来源文件元数据ID，关联cirucit_file_metadata.id',
  `wire_no` varchar(50) NOT NULL COMMENT '线号（网络标识）',
  `from_node` varchar(100) NOT NULL COMMENT 'From节点名',
  `from_pin` varchar(50) NOT NULL COMMENT 'From孔位',
  `to_node` varchar(100) NOT NULL COMMENT 'To节点名',
  `to_pin` varchar(50) NOT NULL COMMENT 'To孔位',
  `wire_diameter` decimal(5,2) DEFAULT NULL COMMENT '线径',
  `wire_color` varchar(50) DEFAULT NULL COMMENT '线色',
  `wire_gauge` varchar(50) DEFAULT NULL COMMENT '线规',
  `wire_length` decimal(8,2) DEFAULT NULL COMMENT '线长',
  `module_code` varchar(50) DEFAULT NULL COMMENT '模块代码',
  `create_time` datetime NOT NULL DEFAULT (now()) COMMENT '创建时间',
  `is_delete` tinyint NOT NULL DEFAULT '0' COMMENT '逻辑删除：0-未删除，1-已删除',
  PRIMARY KEY (`id`),
  KEY `idx_project_vehicle_wire` (`project_id`,`vehicle_model_id`,`wire_no`),
  KEY `idx_project_vehicle_nodes` (`project_id`,`vehicle_model_id`,`from_node`,`to_node`),
  KEY `idx_file_metadata` (`file_metadata_id`),
  KEY `idx_file_id` (`file_id`) USING BTREE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='线缆连接表';

-- 数据导出被取消选择。

-- 导出  表 v_circuit.cirucit_file_metadata 结构
CREATE TABLE IF NOT EXISTS `cirucit_file_metadata` (
  `id` bigint NOT NULL COMMENT '主键id',
  `parent_id` bigint DEFAULT NULL COMMENT '所属压缩包文件ID（自关联）',
  `file_id` bigint NOT NULL COMMENT '文件id',
  `project_id` bigint NOT NULL COMMENT '项目id',
  `vehicle_model_id` bigint NOT NULL COMMENT '车型id',
  `original_name` varchar(500) NOT NULL DEFAULT '' COMMENT '原始文件名称(含扩展名)',
  `file_size` bigint NOT NULL COMMENT '文件大小',
  `mime_type` varchar(100) DEFAULT '' COMMENT 'MIME类型，如 application/zip',
  `is_archive` tinyint NOT NULL DEFAULT '0' COMMENT '是否为压缩包,0：否，1：是',
  `relative_path` varchar(1000) DEFAULT '' COMMENT '压缩包内相对路径（仅解压文件有值）',
  `parse_status` varchar(50) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL DEFAULT 'none' COMMENT '解析状态：none/parsing/completed/failed',
  `storage_key` varchar(500) NOT NULL COMMENT '对象存储键（唯一标识对象）',
  `parse_result_storage_key` varchar(500) DEFAULT '' COMMENT '解析结果对象存储键',
  `create_time` datetime NOT NULL DEFAULT (now()) COMMENT '创建时间',
  `update_time` datetime NOT NULL DEFAULT (now()) ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  `is_delete` tinyint NOT NULL DEFAULT '0' COMMENT '逻辑删除：0-未删除，1-已删除',
  PRIMARY KEY (`id`),
  UNIQUE KEY `idx_storage_key` (`storage_key`),
  KEY `idx_file_id` (`file_id`),
  KEY `idx_parent_id` (`parent_id`),
  KEY `idx_parse_result_storage_key` (`parse_result_storage_key`) USING BTREE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='文件元数据表';

-- 数据导出被取消选择。

-- 导出  表 v_circuit.cirucit_file_table_extractor_task 结构
CREATE TABLE IF NOT EXISTS `cirucit_file_table_extractor_task` (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '主键ID',
  `file_metadata_id` bigint NOT NULL COMMENT '关联的file_metadata表ID',
  `user_id` bigint NOT NULL COMMENT '文件所属用户ID（冗余加速查询）',
  `project_id` bigint NOT NULL COMMENT '项目id',
  `vehicle_model_id` bigint NOT NULL COMMENT '车型id',
  `parse_type` varchar(50) NOT NULL DEFAULT 'excel' COMMENT '解析类型：excel/csv/pdf/custom',
  `status` varchar(20) NOT NULL DEFAULT 'pending' COMMENT '状态：pending/parsing/completed/failed/cancelled',
  `progress` tinyint unsigned NOT NULL DEFAULT '0' COMMENT '进度百分比 0-100',
  `total_rows` int unsigned DEFAULT NULL COMMENT '解析出的总行数（表格类有效）',
  `parse_start_time` datetime DEFAULT NULL COMMENT '解析开始时间',
  `parse_end_time` datetime DEFAULT NULL COMMENT '解析结束时间',
  `error_message` varchar(2000) DEFAULT NULL COMMENT '失败时的错误信息',
  `result_storage_key` varchar(2000) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci DEFAULT NULL COMMENT '解析结果存储键（MinIO）',
  `create_time` datetime NOT NULL DEFAULT (now()) COMMENT '创建时间',
  `update_time` datetime NOT NULL DEFAULT (now()) ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  `is_delete` tinyint NOT NULL DEFAULT '0' COMMENT '逻辑删除：0-未删除，1-已删除',
  PRIMARY KEY (`id`),
  KEY `idx_file_item_id` (`file_metadata_id`),
  KEY `idx_user_id` (`user_id`),
  KEY `idx_status` (`status`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='文件解析任务表';

-- 数据导出被取消选择。

-- 导出  表 v_circuit.project 结构
CREATE TABLE IF NOT EXISTS `project` (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '主键',
  `name` varchar(200) NOT NULL COMMENT '项目/空间名称',
  `description` varchar(500) DEFAULT NULL COMMENT '描述',
  `creator_id` bigint NOT NULL COMMENT '创建者/管理员用户ID',
  `status` varchar(20) NOT NULL DEFAULT 'active' COMMENT '状态：active-启用，inactive-停用',
  `create_time` datetime NOT NULL DEFAULT (now()) COMMENT '创建时间',
  `update_time` datetime NOT NULL DEFAULT (now()) ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  `is_delete` tinyint NOT NULL DEFAULT '0' COMMENT '逻辑删除',
  PRIMARY KEY (`id`),
  UNIQUE KEY `idx_name` (`name`),
  KEY `idx_creator_id` (`creator_id`) USING BTREE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='项目/空间表';

-- 数据导出被取消选择。

-- 导出  表 v_circuit.sys_log 结构
CREATE TABLE IF NOT EXISTS `sys_log` (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '主键',
  `user_id` bigint DEFAULT NULL COMMENT '调用用户ID（若已登录）',
  `request_method` varchar(10) NOT NULL COMMENT '请求方法：GET/POST/PUT/DELETE',
  `request_uri` varchar(500) NOT NULL COMMENT '请求URI（不含域名）',
  `request_params` text COMMENT '请求参数（JSON格式，QueryString或RequestBody摘要）',
  `response_status` int DEFAULT NULL COMMENT 'HTTP响应状态码',
  `time_cost` int DEFAULT NULL COMMENT '接口执行耗时（毫秒）',
  `class_name` varchar(500) DEFAULT NULL COMMENT '执行类名',
  `method_name` varchar(200) DEFAULT NULL COMMENT '执行方法名',
  `ip_address` varchar(45) DEFAULT NULL COMMENT '客户端IP',
  `user_agent` varchar(500) DEFAULT NULL COMMENT 'User-Agent',
  `exception` text COMMENT '异常信息（若发生）',
  `create_time` datetime NOT NULL DEFAULT (now()) COMMENT '记录时间',
  PRIMARY KEY (`id`),
  KEY `idx_user_id` (`user_id`),
  KEY `idx_create_time` (`create_time`),
  KEY `idx_request_uri` (`request_uri`(100))
) ENGINE=InnoDB AUTO_INCREMENT=2095393718101348354 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='系统日志表';

-- 数据导出被取消选择。

-- 导出  表 v_circuit.sys_role 结构
CREATE TABLE IF NOT EXISTS `sys_role` (
  `id` bigint NOT NULL COMMENT '主键id',
  `role_code` varchar(50) NOT NULL DEFAULT '' COMMENT '角色代码(role_admin,role_user)',
  `role_name` varchar(50) DEFAULT NULL COMMENT '角色名称',
  `create_time` datetime NOT NULL DEFAULT (now()) COMMENT '创建时间',
  `update_time` datetime NOT NULL DEFAULT (now()) ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  `is_delete` tinyint(1) NOT NULL DEFAULT (0) COMMENT '是否删除',
  PRIMARY KEY (`id`),
  UNIQUE KEY `idx_role_code` (`role_code`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='角色表';

-- 数据导出被取消选择。

-- 导出  表 v_circuit.sys_user 结构
CREATE TABLE IF NOT EXISTS `sys_user` (
  `id` bigint NOT NULL COMMENT '主键id',
  `username` varchar(50) NOT NULL DEFAULT '' COMMENT '用户名',
  `password` varchar(512) NOT NULL COMMENT '密码',
  `create_time` datetime DEFAULT (now()) COMMENT '创建时间',
  `update_time` datetime DEFAULT (now()) ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  `is_delete` tinyint NOT NULL DEFAULT (0) COMMENT '是否删除',
  PRIMARY KEY (`id`),
  UNIQUE KEY `idx_username` (`username`) USING BTREE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

-- 数据导出被取消选择。

-- 导出  表 v_circuit.sys_user_project 结构
CREATE TABLE IF NOT EXISTS `sys_user_project` (
  `id` bigint NOT NULL COMMENT '主键id',
  `user_id` bigint NOT NULL COMMENT '用户id',
  `project_id` bigint NOT NULL COMMENT '项目id',
  `create_time` datetime NOT NULL DEFAULT (now()) COMMENT '绑定时间',
  `is_delete` tinyint NOT NULL DEFAULT (0) COMMENT '逻辑删除：0-未删除，1-已删除',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_poject_id_user_id` (`project_id`,`user_id`) USING BTREE,
  KEY `idx_user_id` (`user_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='用户-项目对应关系表';

-- 数据导出被取消选择。

-- 导出  表 v_circuit.sys_user_role 结构
CREATE TABLE IF NOT EXISTS `sys_user_role` (
  `user_id` bigint NOT NULL COMMENT '用户id',
  `role_id` bigint NOT NULL COMMENT '角色id',
  `create_time` datetime NOT NULL DEFAULT (now()) COMMENT '绑定时间',
  `is_delete` tinyint NOT NULL DEFAULT (0) COMMENT '逻辑删除：0-未删除，1-已删除',
  PRIMARY KEY (`user_id`,`role_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='用户-角色对应关系表';

-- 数据导出被取消选择。

-- 导出  表 v_circuit.vehicle_model 结构
CREATE TABLE IF NOT EXISTS `vehicle_model` (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '车型ID',
  `project_id` bigint NOT NULL COMMENT '所属项目ID',
  `vin` varchar(100) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci DEFAULT NULL COMMENT 'vin',
  `brand_name` varchar(100) NOT NULL COMMENT '品牌名称',
  `series_name` varchar(200) NOT NULL COMMENT '车系名称',
  `model_name` varchar(200) NOT NULL COMMENT '车型名称',
  `year` int DEFAULT NULL COMMENT '年款',
  `creator_id` bigint NOT NULL COMMENT '创建人用户ID',
  `create_time` datetime NOT NULL DEFAULT (now()) COMMENT '创建时间',
  `is_delete` tinyint NOT NULL DEFAULT '0' COMMENT '逻辑删除',
  PRIMARY KEY (`id`),
  UNIQUE KEY `idx_vin` (`vin`),
  KEY `idx_project_id` (`project_id`),
  KEY `idx_creator_id` (`creator_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='车型表（含品牌、车系、创建人）';

-- 数据导出被取消选择。

/*!40103 SET TIME_ZONE=IFNULL(@OLD_TIME_ZONE, 'system') */;
/*!40101 SET SQL_MODE=IFNULL(@OLD_SQL_MODE, '') */;
/*!40014 SET FOREIGN_KEY_CHECKS=IFNULL(@OLD_FOREIGN_KEY_CHECKS, 1) */;
/*!40101 SET CHARACTER_SET_CLIENT=@OLD_CHARACTER_SET_CLIENT */;
/*!40111 SET SQL_NOTES=IFNULL(@OLD_SQL_NOTES, 1) */;
