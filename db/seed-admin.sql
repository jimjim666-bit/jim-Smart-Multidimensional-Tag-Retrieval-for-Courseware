-- =============================================================================
-- E · 测试账号与公共标签种子数据（在 db/schema.sql 之后执行一次）
--
-- 用法：
--   mysql -u root -p taglib < db/schema.sql
--   mysql -u root -p taglib < db/seed-admin.sql
--
-- 测试账号：
--   admin / Admin@123456   管理员，可进入 /admin 后台
--   demo  / Demo@123456    普通用户，用于验证 403 ADMIN_REQUIRED
--
-- 说明：
--   * 两条 INSERT 都按 username 幂等，重复执行只会把密码/角色/状态重置回初始值；
--   * 公共标签按 (scope, dimension, tag_name, creator_id) 唯一键幂等，
--     creator_id 固定 0，scope 固定 PUBLIC，与后台新增标签的口径一致。
-- =============================================================================

INSERT INTO `user` (username, password_hash, nickname, role, status)
VALUES ('admin', '$2a$10$GsS8maTReKmu21ec8D1aA.xHDZ0zbos2o93GIRyrBKlhDNWt0KKdC', '系统管理员', 'ADMIN', 'ACTIVE')
ON DUPLICATE KEY UPDATE
    password_hash = VALUES(password_hash),
    nickname      = VALUES(nickname),
    role          = VALUES(role),
    status        = VALUES(status),
    failed_login_count = 0,
    locked_until  = NULL;

INSERT INTO `user` (username, password_hash, nickname, role, status)
VALUES ('demo', '$2a$10$nMDpB0m4zqx.YorJQnvubOy0YU2p3l0Df1TIU6BueQQ8YDtysnytq', '演示用户', 'USER', 'ACTIVE')
ON DUPLICATE KEY UPDATE
    password_hash = VALUES(password_hash),
    nickname      = VALUES(nickname),
    role          = VALUES(role),
    status        = VALUES(status),
    failed_login_count = 0,
    locked_until  = NULL;

INSERT INTO tag (tag_name, dimension, scope, creator_id, status) VALUES
    ('数据结构', 'COURSE', 'PUBLIC', 0, 'ACTIVE'),
    ('操作系统', 'COURSE', 'PUBLIC', 0, 'ACTIVE'),
    ('计算机网络', 'COURSE', 'PUBLIC', 0, 'ACTIVE'),
    ('数据库原理', 'COURSE', 'PUBLIC', 0, 'ACTIVE'),
    ('高等数学', 'COURSE', 'PUBLIC', 0, 'ACTIVE'),
    ('大学英语', 'COURSE', 'PUBLIC', 0, 'ACTIVE'),
    ('期中考试', 'EXAM', 'PUBLIC', 0, 'ACTIVE'),
    ('期末考试', 'EXAM', 'PUBLIC', 0, 'ACTIVE'),
    ('考研真题', 'EXAM', 'PUBLIC', 0, 'ACTIVE'),
    ('课件', 'MATERIAL', 'PUBLIC', 0, 'ACTIVE'),
    ('习题集', 'MATERIAL', 'PUBLIC', 0, 'ACTIVE'),
    ('复习笔记', 'MATERIAL', 'PUBLIC', 0, 'ACTIVE'),
    ('2024', 'YEAR', 'PUBLIC', 0, 'ACTIVE'),
    ('2025', 'YEAR', 'PUBLIC', 0, 'ACTIVE'),
    ('2026', 'YEAR', 'PUBLIC', 0, 'ACTIVE')
ON DUPLICATE KEY UPDATE
    status = 'ACTIVE';