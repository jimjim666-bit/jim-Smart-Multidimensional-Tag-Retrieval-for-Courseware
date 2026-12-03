package com.taglib.admin.mapper;

import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 统计口径的回归护栏：聚合 SQL 一旦退回“只按当前 ACTIVE 状态回填历史”，
 * 这里会直接失败。真正的数值验证由 admin-smoke-test 与真机联调负责。
 */
class DailyStatisticsMapperSqlTest {

    @Test
    void activeResourcesCountsHistoricalStockWithoutBackfillingBlockedStatus() throws Exception {
        String sql = read("mapper/DailyStatisticsMapper.xml");

        assertTrue(sql.contains("r.status = 'ACTIVE' AND r.deleted_at IS NULL"),
                "ACTIVE 存量必须排除已逻辑删除的资源");
        assertTrue(sql.contains("r.status = 'BLOCKED'"),
                "下架资源要按下架时间分段，而不是从所有历史日期中扣除");
        assertTrue(sql.contains("CONVERT_TZ(r.updated_at"),
                "下架时间用 updated_at 近似，并按北京时间归日");
        assertTrue(sql.contains("r.status = 'DELETED'"),
                "已删除资源在删除当天之前仍应计入历史存量");
        assertTrue(sql.contains("CONVERT_TZ(r.deleted_at"),
                "删除时间按北京时间归日，避免跨日偏差");
        assertFalse(sql.contains("r.status <> 'DELETED' AND"),
                "不能用“非删除”粗口径把 BLOCKED 也算作活跃资源");
    }

    private String read(String classpath) throws Exception {
        ClassPathResource resource = new ClassPathResource(classpath);
        try (InputStream in = resource.getInputStream()) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }
}