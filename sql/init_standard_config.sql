-- 在 v_circuit_v2.sql 建表并创建项目后执行，将 NULL 替换为目标 project.id。
-- 来源：frontend/src/stores/nodeTheme.ts 和组件内的 relaySymbol.ts、fuseSymbol.ts。
-- 已有配置（含逻辑删除行）保留。符号几何由前端组件提供默认渲染。
USE `v_circuit_v2`;
SET @project_id = NULL;

START TRANSACTION;

INSERT INTO `circuit_standard_shape_style` (`id`, `project_id`, `shape_key`, `tokens`)
SELECT UUID_SHORT() & 9223372036854775807, p.id, seed.shape_key, seed.tokens
FROM `project` AS p
CROSS JOIN (
    SELECT 'circuit-component' AS shape_key, '{"fill":"#c5e5f6","stroke":"#040000","strokeWidth":1,"rx":0,"fontColor":"#000000","fontSize":11,"fontWeight":400,"fontFamily":"''Microsoft YaHei'', ''PingFang SC'', sans-serif"}' AS tokens
    UNION ALL SELECT 'circuit-power-box', '{"fill":"#dbdddd","stroke":"#040000","strokeWidth":1,"rx":0,"fontColor":"#000000","fontSize":11,"fontWeight":400,"fontFamily":"''Microsoft YaHei'', ''PingFang SC'', sans-serif"}'
    UNION ALL SELECT 'circuit-component-incomplete', '{"fill":"#c5e5f6","stroke":"#040000","strokeWidth":1,"rx":0,"fontColor":"#000000","fontSize":11,"fontWeight":400,"fontFamily":"''Microsoft YaHei'', ''PingFang SC'', sans-serif"}'
    UNION ALL SELECT 'circuit-relay', '{"fill":"#dbdddd","stroke":"#040000","strokeWidth":1,"fontColor":"#000000"}'
    UNION ALL SELECT 'fuse_box', '{"fill":"#dbdddd","stroke":"#000000","strokeWidth":1,"rx":0,"fontColor":"#374151","fontSize":12,"fontWeight":700,"fontFamily":"''Microsoft YaHei'', ''PingFang SC'', sans-serif"}'
    UNION ALL SELECT 'circuit-ground', '{"stroke":"#111827","fontColor":"#111827","fontSize":9,"fontWeight":600,"fontFamily":"''Microsoft YaHei'', ''PingFang SC'', sans-serif"}'
    UNION ALL SELECT 'circuit-terminal', '{"stroke":"#111827","fontColor":"#111827","fontSize":10,"fontWeight":400,"fontFamily":"''Microsoft YaHei'', ''PingFang SC'', sans-serif"}'
    UNION ALL SELECT 'circuit-twisted', '{"stroke":"#123c5c"}'
    UNION ALL SELECT 'circuit-power', '{"stroke":"#111827","fontColor":"#111827","fontSize":10,"fontWeight":400,"fontFamily":"''Microsoft YaHei'', ''PingFang SC'', sans-serif"}'
    UNION ALL SELECT 'circuit-wire', '{"outerWidth":3,"innerWidth":0.8}'
) AS seed
WHERE p.id = @project_id AND p.is_delete = 0
  AND NOT EXISTS (
      SELECT 1 FROM `circuit_standard_shape_style` AS existing
      WHERE existing.project_id = p.id AND existing.shape_key = seed.shape_key
  );

INSERT INTO `circuit_standard_fuse_color` (`id`, `project_id`, `fuse_key`, `color`)
SELECT UUID_SHORT() & 9223372036854775807, p.id, seed.fuse_key, seed.color
FROM `project` AS p
CROSS JOIN (
    SELECT 'fuse_25a' AS fuse_key, '#ecbe77' AS color
    UNION ALL SELECT 'fuse_5a', '#c54f1d'
    UNION ALL SELECT 'fuse_7_5a', '#62431e'
    UNION ALL SELECT 'fuse_20a', '#efea3a'
    UNION ALL SELECT 'fuse_30a', '#2a893b'
    UNION ALL SELECT 'fuse_15a', '#1c489d'
    UNION ALL SELECT 'fuse_10a', '#e6221d'
    UNION ALL SELECT 'fuse_40a', '#dd4212'
    UNION ALL SELECT 'fuse_large', '#ffffff'
) AS seed
WHERE p.id = @project_id AND p.is_delete = 0
  AND NOT EXISTS (
      SELECT 1 FROM `circuit_standard_fuse_color` AS existing
      WHERE existing.project_id = p.id AND existing.fuse_key = seed.fuse_key
  );

COMMIT;
