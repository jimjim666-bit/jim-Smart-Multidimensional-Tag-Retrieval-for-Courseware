-- =============================================================================
-- E · 可选演示数据（让后台统计/资源审核页有内容可看，不是上线必需）
--
-- 前置：db/schema.sql、db/seed-admin.sql（需要 demo 用户）
-- 用法：mysql -u root -p taglib < db/seed-demo.sql
--       然后登录后台点“重算统计”，或直接 POST /api/admin/stats/rebuild?days=14
--
-- 说明：
--   * 资源创建时间落在最近 10 天内，download_record 分布在最近 10 天，
--     用于验证 EXT-06 聚合与 ECharts 折线图；
--   * 演示资源不带 file_object（fileName/fileSize 为空），不影响审核与统计；
--   * 重复执行是安全的：已存在同名资源或已有下载记录时不会再插入。
-- =============================================================================

INSERT INTO resource (owner_id, title, description, material_type, visibility, status,
                      download_count, like_count, dislike_count, created_at, updated_at)
SELECT u.user_id,
       t.title,
       t.description,
       t.material_type,
       t.visibility,
       'ACTIVE',
       t.download_count,
       t.like_count,
       t.dislike_count,
       DATE_SUB(UTC_TIMESTAMP(), INTERVAL t.days_ago DAY),
       DATE_SUB(UTC_TIMESTAMP(), INTERVAL t.days_ago DAY)
FROM `user` u
JOIN (
    SELECT '数据结构第 1 章：线性表' AS title, '顺序表、链表与复杂度分析，配套课堂例题。' AS description, 'COURSEWARE' AS material_type, 'PUBLIC' AS visibility, 10 AS download_count, 3 AS like_count, 0 AS dislike_count, 9 AS days_ago
    UNION ALL SELECT '操作系统实验指导书', '进程调度与内存管理实验步骤，含实验报告模板。', 'COURSEWARE', 'PUBLIC', 8, 2, 1, 8
    UNION ALL SELECT '计算机网络期末试卷（A 卷）', '2025 学年第一学期期末考试真题，含参考答案。', 'EXAM', 'PUBLIC', 10, 5, 0, 7
    UNION ALL SELECT '高等数学复习笔记', '极限、导数、积分三大板块的公式与易错点整理。', 'NOTE', 'PRIVATE', 6, 4, 0, 6
    UNION ALL SELECT '大学英语四级听力练习', '近三年听力真题音频与文本，按题型分类。', 'EXERCISE', 'PUBLIC', 5, 1, 0, 5
    UNION ALL SELECT '数据库原理习题集', '关系代数、SQL、范式分解练习题。', 'EXERCISE', 'PUBLIC', 7, 2, 0, 4
    UNION ALL SELECT '考研数学真题解析', '近十年真题按知识点重排，附详细解析。', 'EXAM', 'PUBLIC', 9, 6, 1, 3
    UNION ALL SELECT '软件工程课程课件', '需求分析、UML 建模与测试方法课件。', 'COURSEWARE', 'PUBLIC', 4, 1, 0, 2
    UNION ALL SELECT '编译原理实验讲义', '词法分析、语法分析实验环境说明。', 'NOTE', 'PRIVATE', 3, 0, 0, 1
    UNION ALL SELECT '线性代数期末复习提纲', '矩阵、特征值、二次型重点梳理。', 'NOTE', 'PUBLIC', 2, 1, 0, 0
) t
WHERE u.username = 'demo'
  AND NOT EXISTS (
      SELECT 1 FROM resource r WHERE r.owner_id = u.user_id AND r.title = t.title
  );

-- 演示下载记录：每个演示资源每天 1 条 SUCCESS，最近 10 天
INSERT INTO download_record (resource_id, user_id, result, created_at)
SELECT r.resource_id,
       u.user_id,
       'SUCCESS',
       DATE_SUB(UTC_TIMESTAMP(), INTERVAL d.n DAY)
FROM resource r
JOIN `user` u ON u.username = 'demo'
JOIN (
    SELECT 0 AS n UNION ALL SELECT 1 UNION ALL SELECT 2 UNION ALL SELECT 3
    UNION ALL SELECT 4 UNION ALL SELECT 5 UNION ALL SELECT 6 UNION ALL SELECT 7
    UNION ALL SELECT 8 UNION ALL SELECT 9
) d
WHERE r.title IN (
    '数据结构第 1 章：线性表',
    '操作系统实验指导书',
    '计算机网络期末试卷（A 卷）',
    '高等数学复习笔记',
    '大学英语四级听力练习',
    '数据库原理习题集',
    '考研数学真题解析',
    '软件工程课程课件',
    '编译原理实验讲义',
    '线性代数期末复习提纲'
)
AND NOT EXISTS (SELECT 1 FROM download_record);