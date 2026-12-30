-- 자동 실행되지 않는다. user-role-2-drop-legacy.sql 실행 전에만 쓸 수 있다. user 서비스를 멈춘 뒤 실행한다.
RENAME TABLE
    `user`.`user_role` TO `user`.`user_role_new`,
    `user`.`user_role_old` TO `user`.`user_role`;

-- 전환 뒤에 부여된 역할은 옛 테이블에 없으므로 채운다.
INSERT INTO `user`.`user_role` (id, user_id, role_id, created_at, updated_at)
SELECT UUID_SHORT(), n.user_id, r.id, n.granted_at, n.granted_at
FROM `user`.`user_role_new` n
JOIN `user`.`role` r ON r.name = n.role
LEFT JOIN `user`.`user_role` o ON o.user_id = n.user_id AND o.role_id = r.id
WHERE o.id IS NULL;
