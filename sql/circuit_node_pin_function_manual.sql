-- 已创建针脚定义表的数据库执行此增量脚本，允许保存手动录入记录。
ALTER TABLE `circuit_node_pin_function`
  MODIFY COLUMN `file_metadata_id` bigint DEFAULT NULL
  COMMENT '来源PDF，关联cirucit_file_metadata.id；手动录入为空';
