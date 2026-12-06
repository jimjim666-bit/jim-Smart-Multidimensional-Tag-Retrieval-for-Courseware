package com.taglib.admin.entity;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.Instant;

/**
 * 审计日志（SRS EXT-02 / 表 4.1.9）。
 *
 * <p>只追加：本工程不提供修改、删除审计日志的接口。detail 字段写入前统一脱敏并截断到 500 字符，
 * 密码、会话令牌等敏感信息不得进入该表。</p>
 */
@Data
@TableName("audit_log")
public class AuditLog {

    @TableId(value = "audit_id", type = IdType.INPUT)
    private String auditId;

    /** 实际操作者；定时任务等系统行为固定写 0（系统账号） */
    private Long actorId;

    /** 稳定操作码，如 DELETE_RESOURCE / UPDATE_TAG / DISABLE_TAG */
    private String action;

    /** 业务对象类型，如 RESOURCE / TAG / TASK */
    private String targetType;

    private Long targetId;

    /** 结构化、脱敏后的变更摘要（JSON 或纯文本），最长 500 字符 */
    private String detail;

    /** SUCCESS / FAILURE */
    private String result;

    @TableField(fill = FieldFill.INSERT)
    private Instant createdAt;
}