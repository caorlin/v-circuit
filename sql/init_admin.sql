-- Run after importing v_circuit_v2.sql. Initial login: admin / 123456.
USE `v_circuit_v2`;

DELIMITER $$
CREATE PROCEDURE `init_v_circuit_admin`()
BEGIN
    DECLARE admin_role_id BIGINT;
    DECLARE current_role_deleted TINYINT;
    DECLARE new_user_id BIGINT;
    DECLARE EXIT HANDLER FOR SQLEXCEPTION
    BEGIN
        ROLLBACK;
        RESIGNAL;
    END;

    START TRANSACTION;

    IF NOT EXISTS (SELECT 1 FROM `sys_user` WHERE `username` = 'admin' FOR UPDATE) THEN
        SELECT MAX(`id`), MAX(`is_delete`)
        INTO admin_role_id, current_role_deleted
        FROM `sys_role`
        WHERE `role_code` = 'system_admin'
        FOR UPDATE;

        IF current_role_deleted = 1 THEN
            SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'The system_admin role is soft-deleted';
        END IF;

        IF admin_role_id IS NULL THEN
            SET admin_role_id = CAST(CONV(HEX(RANDOM_BYTES(7)), 16, 10) AS UNSIGNED) + 1152921504606846976;
            INSERT INTO `sys_role` (`id`, `role_code`, `role_name`)
            VALUES (admin_role_id, 'system_admin', '系统管理员');
        END IF;

        SET new_user_id = CAST(CONV(HEX(RANDOM_BYTES(7)), 16, 10) AS UNSIGNED) + 1152921504606846976;
        INSERT INTO `sys_user` (`id`, `username`, `password`)
        VALUES (new_user_id, 'admin', MD5(CONCAT('123456', 'forcartech')));

        INSERT INTO `sys_user_role` (`user_id`, `role_id`)
        VALUES (new_user_id, admin_role_id);
    END IF;

    COMMIT;
END$$
DELIMITER ;

CALL `init_v_circuit_admin`();
DROP PROCEDURE `init_v_circuit_admin`;
