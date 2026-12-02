-- ============================================================
-- 线色字典：dict_wire_color（基色）+ dict_wire_color_alias（别名）
-- 设计原则：
--   1. 字典是唯一真源（决策 #3），出图色值以数据库为准，方便人工扩展；
--   2. 双色由两个基色在解析时组合，不进字典；
--   3. 跨表一律软关联（别名仅持有 color_code，无外键）；
--   4. 每个字段均写 COMMENT，字符集/排序规则与现有表保持一致。
-- 本文件为新增迁移脚本，不改动 v_circuit.sql 的历史内容。
-- ============================================================

-- 基色表：只存单色基色
CREATE TABLE IF NOT EXISTS `dict_wire_color` (
  `id`         bigint       NOT NULL                COMMENT '主键',
  `color_code` varchar(20)  NOT NULL                COMMENT '色码，如 r/y/sb，全局唯一',
  `name_zh`    varchar(50)  NOT NULL                COMMENT '中文名，如 红色',
  `css_hex`    varchar(20)  NOT NULL                COMMENT 'CSS 色值，如 #CC0000',
  `sort_no`    int          NOT NULL DEFAULT '0'    COMMENT '排序号',
  `enabled`    tinyint      NOT NULL DEFAULT '1'    COMMENT '是否启用：1-启用 0-停用',
  `remark`     varchar(200) DEFAULT NULL            COMMENT '备注',
  `create_time` datetime    NOT NULL DEFAULT (now()) COMMENT '创建时间',
  `update_time` datetime    NOT NULL DEFAULT (now()) ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  `is_delete`  tinyint      NOT NULL DEFAULT '0'    COMMENT '逻辑删除：0-未删除，1-已删除',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_color_code` (`color_code`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='线色基色字典表';

-- 别名表：让 R/红/RED/rt/bl 等写法都命中同一个 color_code
-- alias 统一存储归一化形式：trim + 去掉所有空格 + 全角转半角 + 小写
CREATE TABLE IF NOT EXISTS `dict_wire_color_alias` (
  `id`         bigint       NOT NULL                COMMENT '主键',
  `alias`      varchar(50)  NOT NULL                COMMENT '归一化后的别名（唯一）',
  `color_code` varchar(20)  NOT NULL                COMMENT '指向基色色码（软关联，无外键）',
  `source`     varchar(20)  NOT NULL DEFAULT 'manual' COMMENT '来源：system-预置 / manual-人工补',
  `remark`     varchar(200) DEFAULT NULL            COMMENT '备注',
  `create_time` datetime    NOT NULL DEFAULT (now()) COMMENT '创建时间',
  `update_time` datetime    NOT NULL DEFAULT (now()) ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  `is_delete`  tinyint      NOT NULL DEFAULT '0'    COMMENT '逻辑删除：0-未删除，1-已删除',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_alias` (`alias`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='线色别名映射表';

-- ============================================================
-- 预置 13 个基色（色值以 #CC0000 系为准；b/br 及 5 个前端无对应值的沿用后端现值）
-- ============================================================
INSERT IGNORE INTO `dict_wire_color` (`id`, `color_code`, `name_zh`, `css_hex`, `sort_no`, `enabled`, `remark`) VALUES
(101, 'r',  '红色',   '#CC0000', 1,  1, '改，原 #FF0000'),
(102, 'g',  '绿色',   '#00CC00', 2,  1, '改，原 #00AA00'),
(103, 'l',  '蓝色',   '#0033CC', 3,  1, '改，原 #0066FF'),
(104, 'w',  '白色',   '#CCCCCC', 4,  1, '改，原 #FFFFFF'),
(105, 'y',  '黄色',   '#CCCC00', 5,  1, '改，原 #FFCC00'),
(106, 'gr', '灰色',   '#888888', 6,  1, '改，原 #808080'),
(107, 'b',  '黑色',   '#000000', 7,  1, '不变'),
(108, 'br', '棕色',   '#8B4513', 8,  1, '不变'),
(109, 'o',  '橙色',   '#FF8800', 9,  1, '前端无对应值，沿用后端现值'),
(110, 'v',  '紫色',   '#9932CC', 10, 1, '前端无对应值，沿用后端现值'),
(111, 'lg', '浅绿色', '#90EE90', 11, 1, '前端无对应值，沿用后端现值'),
(112, 'sb', '天蓝色', '#87CEEB', 12, 1, '前端无对应值，沿用后端现值'),
(113, 'p',  '粉色',   '#FF69B4', 13, 1, '前端无对应值，沿用后端现值');

-- ============================================================
-- 预置别名（source='system'）。归一化形式：小写、去空格、全角转半角。
-- 注意冲突核对：bl(德标蓝)->l、bk(黑)->b、bu(蓝)->l、br(棕)->br、gr(灰)->gr，已逐一核对无错配。
-- ============================================================
INSERT IGNORE INTO `dict_wire_color_alias` (`id`, `alias`, `color_code`, `source`) VALUES
-- 中文
(1001, '红',       'r',  'system'),
(1002, '红色',     'r',  'system'),
(1003, '绿',       'g',  'system'),
(1004, '绿色',     'g',  'system'),
(1005, '蓝',       'l',  'system'),
(1006, '蓝色',     'l',  'system'),
(1007, '黑',       'b',  'system'),
(1008, '黑色',     'b',  'system'),
(1009, '白',       'w',  'system'),
(1010, '白色',     'w',  'system'),
(1011, '黄',       'y',  'system'),
(1012, '黄色',     'y',  'system'),
(1013, '灰',       'gr', 'system'),
(1014, '灰色',     'gr', 'system'),
(1015, '棕',       'br', 'system'),
(1016, '棕色',     'br', 'system'),
(1017, '橙',       'o',  'system'),
(1018, '橙色',     'o',  'system'),
(1019, '紫',       'v',  'system'),
(1020, '紫色',     'v',  'system'),
(1021, '粉',       'p',  'system'),
(1022, '粉色',     'p',  'system'),
(1023, '浅绿',     'lg', 'system'),
(1024, '浅绿色',   'lg', 'system'),
(1025, '天蓝',     'sb', 'system'),
(1026, '天蓝色',   'sb', 'system'),
-- 英文
(1027, 'red',        'r',  'system'),
(1028, 'green',      'g',  'system'),
(1029, 'blue',       'l',  'system'),
(1030, 'black',      'b',  'system'),
(1031, 'white',      'w',  'system'),
(1032, 'yellow',     'y',  'system'),
(1033, 'gray',       'gr', 'system'),
(1034, 'grey',       'gr', 'system'),
(1035, 'brown',      'br', 'system'),
(1036, 'orange',     'o',  'system'),
(1037, 'purple',     'v',  'system'),
(1038, 'violet',     'v',  'system'),
(1039, 'pink',       'p',  'system'),
(1040, 'lightgreen', 'lg', 'system'),
(1041, 'light-green','lg', 'system'),
(1042, 'skyblue',    'sb', 'system'),
(1043, 'sky-blue',   'sb', 'system'),
-- 德标/常见线束缩写
(1044, 'rt', 'r',  'system'),
(1045, 'gn', 'g',  'system'),
(1046, 'bl', 'l',  'system'),
(1047, 'sw', 'b',  'system'),
(1048, 'ws', 'w',  'system'),
(1049, 'ge', 'y',  'system'),
(1050, 'gr', 'gr', 'system'),
(1051, 'br', 'br', 'system'),
(1052, 'or', 'o',  'system'),
(1053, 'vi', 'v',  'system'),
(1054, 'rs', 'p',  'system'),
-- 英文缩写
(1055, 'rd', 'r',  'system'),
(1056, 'gn', 'g',  'system'),
(1057, 'bu', 'l',  'system'),
(1058, 'bk', 'b',  'system'),
(1059, 'bn', 'br', 'system'),
(1060, 'gy', 'gr', 'system'),
(1061, 'og', 'o',  'system'),
(1062, 'vt', 'v',  'system'),
(1063, 'pk', 'p',  'system'),
(1064, 'wh', 'w',  'system'),
(1065, 'ye', 'y',  'system'),
-- 基色 code 自身也算别名（统一查表逻辑）
(1066, 'r',  'r',  'system'),
(1067, 'g',  'g',  'system'),
(1068, 'l',  'l',  'system'),
(1069, 'w',  'w',  'system'),
(1070, 'y',  'y',  'system'),
(1071, 'gr', 'gr', 'system'),
(1072, 'b',  'b',  'system'),
(1073, 'br', 'br', 'system'),
(1074, 'o',  'o',  'system'),
(1075, 'v',  'v',  'system'),
(1076, 'lg', 'lg', 'system'),
(1077, 'sb', 'sb', 'system'),
(1078, 'p',  'p',  'system');

-- ============================================================
-- circuit_wires 增量字段（一次性迁移，原表不动）
--   wire_color_code   : 导入时归一化后的线色编码（如 y/l、#CC0000）
--   wire_color_status : 识别状态 1-已映射 2-未识别 3-空
-- ============================================================
ALTER TABLE `circuit_wires`
    ADD COLUMN `wire_color_code`   varchar(50) DEFAULT NULL COMMENT '线色归一化编码（如 y/l、#CC0000）',
    ADD COLUMN `wire_color_status` tinyint     DEFAULT NULL COMMENT '线色识别状态：1-已映射 2-未识别 3-空';

ALTER TABLE `circuit_wires` ADD INDEX `idx_wire_color_status` (`wire_color_status`);
