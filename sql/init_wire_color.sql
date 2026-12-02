-- 在 v_circuit_v2.sql 建表后执行。0 表示通用模板。
-- 色值取自参考图各色块内部。L/Y 由 l 和 y 组合。
USE `v_circuit_v2`;
SET NAMES utf8mb4;

INSERT INTO `dict_wire_color`
    (`id`, `vehicle_model_id`, `color_code`, `name_zh`, `css_hex`, `sort_no`)
VALUES
    (UUID_SHORT() & 9223372036854775807, 0, 'p',  '粉红', '#FF7FFF', 1),
    (UUID_SHORT() & 9223372036854775807, 0, 'r',  '红',   '#FF0000', 2),
    (UUID_SHORT() & 9223372036854775807, 0, 'o',  '橙',   '#FF7F00', 3),
    (UUID_SHORT() & 9223372036854775807, 0, 'y',  '黄',   '#FFFF00', 4),
    (UUID_SHORT() & 9223372036854775807, 0, 'v',  '紫',   '#BF00FF', 5),
    (UUID_SHORT() & 9223372036854775807, 0, 'gr', '灰',   '#A9A9A9', 6),
    (UUID_SHORT() & 9223372036854775807, 0, 'br', '棕',   '#7F3F00', 7),
    (UUID_SHORT() & 9223372036854775807, 0, 'l',  '蓝',   '#0000FF', 8),
    (UUID_SHORT() & 9223372036854775807, 0, 'w',  '白',   '#FFFFFF', 9),
    (UUID_SHORT() & 9223372036854775807, 0, 'b',  '黑',   '#000000', 10),
    (UUID_SHORT() & 9223372036854775807, 0, 'lg', '浅绿', '#00FF00', 11),
    (UUID_SHORT() & 9223372036854775807, 0, 'sb', '天蓝', '#00BFFF', 12),
    (UUID_SHORT() & 9223372036854775807, 0, 'g',  '绿',   '#009900', 13)
AS incoming
ON DUPLICATE KEY UPDATE
    `name_zh` = incoming.`name_zh`,
    `css_hex` = incoming.`css_hex`,
    `sort_no` = incoming.`sort_no`;
