package com.sky.tms.common;

/**
 * 业务异常：打卡顺序非法、月结锁定后改勤、越权访问他店数据、重复审批等都抛它，
 * 由全局处理器转成 Result.error，避免把堆栈/SQL 细节泄给前端。
 */
public class BizException extends RuntimeException {
    public BizException(String message) {
        super(message);
    }
}
