package com.sky.tms.domain;

import com.sky.tms.common.BizException;

import java.util.*;

/**
 * 状态机纯逻辑：计划 / 配送单 / 停靠任务三套状态流转白名单，非法流转抛 BizException。
 * 计划：DRAFT 草稿 -> PUBLISHED 已发布 -> LOADED 已装车 -> DEPARTED 已发车
 *       -> COMPLETED 已完成（全部签收/异常结案）-> COST_CLOSED 成本已关闭；草稿/已发布可取消。
 * 配送单：PENDING 待排（订货批准预排）-> READY_TO_LOAD 待装车（ERP 发货/WMS 集货）
 *       -> PLANNED 已排计划 -> IN_TRANSIT 在途
 *       -> SIGNED 已签收 / PARTIAL 部分签收 / REJECTED 拒收 / EXCEPTION 异常；
 *       待排/待装车/已排可联动取消（订货取消）。
 * 任务（停靠点）：PENDING 待到店 -> ARRIVED 已到店 -> SIGNED/PARTIAL/REJECTED；任一未签可报 EXCEPTION。
 */
public final class StateMachine {
    private StateMachine() {}

    private static final Map<String, Set<String>> PLAN = new HashMap<>();
    private static final Map<String, Set<String>> ORDER = new HashMap<>();
    private static final Map<String, Set<String>> TASK = new HashMap<>();
    static {
        PLAN.put("DRAFT", set("PUBLISHED", "CANCELLED"));
        PLAN.put("PUBLISHED", set("LOADING", "LOADED", "CANCELLED"));
        PLAN.put("LOADING", set("LOADED"));
        PLAN.put("LOADED", set("DEPARTED"));
        PLAN.put("DEPARTED", set("COMPLETED"));
        PLAN.put("COMPLETED", set("COST_CLOSED"));
        PLAN.put("COST_CLOSED", set());
        PLAN.put("CANCELLED", set());

        ORDER.put("PENDING", set("READY_TO_LOAD", "PLANNED", "CANCELLED"));
        ORDER.put("READY_TO_LOAD", set("PLANNED", "IN_TRANSIT", "CANCELLED"));
        ORDER.put("PLANNED", set("IN_TRANSIT", "PENDING", "READY_TO_LOAD", "CANCELLED"));
        ORDER.put("IN_TRANSIT", set("SIGNED", "PARTIAL", "REJECTED", "EXCEPTION"));
        ORDER.put("EXCEPTION", set("SIGNED", "PARTIAL", "REJECTED", "PLANNED"));
        ORDER.put("SIGNED", set());
        ORDER.put("PARTIAL", set());
        ORDER.put("REJECTED", set());
        ORDER.put("CANCELLED", set());

        TASK.put("PENDING", set("ARRIVED", "EXCEPTION"));
        TASK.put("ARRIVED", set("SIGNED", "PARTIAL", "REJECTED", "EXCEPTION"));
        TASK.put("EXCEPTION", set("ARRIVED", "SIGNED", "PARTIAL", "REJECTED"));
        TASK.put("SIGNED", set());
        TASK.put("PARTIAL", set());
        TASK.put("REJECTED", set());
    }

    private static Set<String> set(String... v) {
        return new HashSet<>(Arrays.asList(v));
    }

    public static boolean canPlan(String from, String to) { return allowed(PLAN, from, to); }
    public static boolean canOrder(String from, String to) { return allowed(ORDER, from, to); }
    public static boolean canTask(String from, String to) { return allowed(TASK, from, to); }

    private static boolean allowed(Map<String, Set<String>> m, String from, String to) {
        Set<String> s = from == null ? null : m.get(from);
        return s != null && s.contains(to);
    }

    public static void requirePlan(String from, String to) {
        if (!canPlan(from, to)) throw new BizException("计划状态不允许从 " + from + " 变为 " + to);
    }
    public static void requireOrder(String from, String to) {
        if (!canOrder(from, to)) throw new BizException("配送单状态不允许从 " + from + " 变为 " + to);
    }
    public static void requireTask(String from, String to) {
        if (!canTask(from, to)) throw new BizException("任务状态不允许从 " + from + " 变为 " + to);
    }

    /** 任务是否已结案（签收/部分/拒收，异常未结案）。 */
    public static boolean taskDone(String status) {
        return "SIGNED".equals(status) || "PARTIAL".equals(status) || "REJECTED".equals(status);
    }
}
