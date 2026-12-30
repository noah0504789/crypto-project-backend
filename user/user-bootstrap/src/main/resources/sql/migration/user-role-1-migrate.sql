-- 자동 실행되지 않는다. user 서비스를 멈춘 뒤 실행한다. 절차: docs/modules/USER.md §9.1
-- 앞 문장이 실패하면 뒤를 실행하지 않는 방식으로 돌려야 한다(mysql 클라이언트에서 --force 금지).

DROP TABLE IF EXISTS `user`.`user_role_new`;

CREATE TABLE `user`.`user_role_new` (
    user_id BIGINT NOT NULL,
    role VARCHAR(20) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_bin NOT NULL,
    granted_at TIMESTAMP(3) NOT NULL,
    PRIMARY KEY (user_id, role),
    CONSTRAINT `fk_user_role_user_id` FOREIGN KEY (user_id) REFERENCES `user`.`user`(id) ON DELETE CASCADE,
    CONSTRAINT `ck_user_role_role` CHECK (role IN ('USER', 'ADMIN'))
);

INSERT INTO `user`.`user_role_new` (user_id, role, granted_at)
SELECT ur.user_id, r.name, ur.created_at
FROM `user`.`user_role` ur
JOIN `user`.`role` r ON r.id = ur.role_id;

-- 건수나 값이 다르면 CHECK 위반으로 멈추고, 테이블은 바뀌지 않는다.
CREATE TEMPORARY TABLE `user`.`user_role_migration_check` (
    count_diff BIGINT NOT NULL CHECK (count_diff = 0),
    value_diff BIGINT NOT NULL CHECK (value_diff = 0)
);

INSERT INTO `user`.`user_role_migration_check` (count_diff, value_diff)
SELECT
    (SELECT COUNT(*) FROM `user`.`user_role`) - (SELECT COUNT(*) FROM `user`.`user_role_new`),
    (SELECT COUNT(*)
     FROM `user`.`user_role` ur
     JOIN `user`.`role` r ON r.id = ur.role_id
     LEFT JOIN `user`.`user_role_new` n
         ON n.user_id = ur.user_id AND n.role = r.name AND n.granted_at = ur.created_at
     WHERE n.user_id IS NULL);

DROP TEMPORARY TABLE `user`.`user_role_migration_check`;

RENAME TABLE
    `user`.`user_role` TO `user`.`user_role_old`,
    `user`.`user_role_new` TO `user`.`user_role`;
