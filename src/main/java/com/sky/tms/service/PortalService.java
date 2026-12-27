package com.sky.tms.service;

import com.sky.tms.common.CurrentUser;
import com.sky.tms.common.R;
import com.sky.tms.mapper.TmsMapper;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.util.*;

/**
 * 门户待办汇总：待发布计划 / 超温报警 / 配送异常 / 车检保险到期 / 驾照到期
 * （仅返回 count>0 的项，total=各 count 之和；link 为前端路由约定）。
 * 司机只看本人待签收任务与本人相关超温/异常；调度/管理员/只读看全局。
 */
@Service
public class PortalService {
    private final TmsMapper mapper;
    public PortalService(TmsMapper mapper) { this.mapper = mapper; }

    public Map<String, Object> todos() {
        CurrentUser user = CurrentUser.get();
        List<Map<String, Object>> items = new ArrayList<>();
        LocalDate today = LocalDate.now();
        String soon = today.plusDays(30).toString();
        String todayStr = today.toString();

        if (!user.isDriver()) {
            int drafts = 0;
            for (Map<String, Object> p : mapper.listPlan()) {
                if ("DRAFT".equals(R.str(p, "status"))) drafts++;
            }
            add(items, "DRAFT_PLAN", "待发布配送计划", drafts, "/plans");

            int pendingOrders = 0;
            for (Map<String, Object> o : mapper.listDeliveryOrder()) {
                if ("PENDING".equals(R.str(o, "status"))) pendingOrders++;
            }
            add(items, "PENDING_ORDER", "待排配送单", pendingOrders, "/orders");

            int vehicleExpiry = 0;
            for (Map<String, Object> v : mapper.listVehicle()) {
                if (expiringSoon(R.str(v, "inspectionExpiry"), todayStr, soon)
                        || expiringSoon(R.str(v, "insuranceExpiry"), todayStr, soon)) {
                    vehicleExpiry++;
                }
            }
            add(items, "VEHICLE_EXPIRY", "车检/保险30天内到期车辆", vehicleExpiry, "/master/vehicles");

            int licenseExpiry = 0;
            for (Map<String, Object> d : mapper.listDriver()) {
                if (expiringSoon(R.str(d, "licenseExpiry"), todayStr, soon)) licenseExpiry++;
            }
            add(items, "LICENSE_EXPIRY", "驾照30天内到期司机", licenseExpiry, "/master/drivers");

            int integrationExceptions = 0;
            for (Map<String, Object> e : mapper.listExceptionRow()) {
                if ("OPEN".equals(R.str(e, "status"))) integrationExceptions++;
            }
            add(items, "INTEGRATION_EXCEPTION", "集成异常待重试", integrationExceptions,
                    "/integration/exceptions");
        } else {
            int myTasks = 0;
            for (Map<String, Object> s : mapper.listPlanStop()) {
                Map<String, Object> plan = mapper.planById(R.lng(s, "planId"));
                if (plan == null || !Objects.equals(user.getDriverId(), R.lng(plan, "driverId"))) {
                    continue;
                }
                if ("DEPARTED".equals(R.str(plan, "status"))
                        && ("PENDING".equals(R.str(s, "status"))
                        || "ARRIVED".equals(R.str(s, "status")))) {
                    myTasks++;
                }
            }
            add(items, "MY_TASK", "我的待签收任务", myTasks, "/driver/tasks");
        }

        // 超温报警（近 7 天）与配送异常任务：司机限本人计划
        String weekAgo = today.minusDays(7).toString();
        int tempAlarms = 0;
        for (Map<String, Object> t : mapper.listTemperatureLog()) {
            if (R.int0(t, "alarm") != 1) continue;
            String recordedAt = R.str(t, "recordedAt");
            if (recordedAt == null || recordedAt.substring(0, 10).compareTo(weekAgo) < 0) continue;
            if (user.isDriver() && !ownPlan(user, R.lng(t, "planId"))) continue;
            tempAlarms++;
        }
        add(items, "TEMP_ALARM", "冷链超温报警（近7天）", tempAlarms, "/reports");

        int exceptions = 0;
        for (Map<String, Object> s : mapper.listPlanStop()) {
            if (!"EXCEPTION".equals(R.str(s, "status"))) continue;
            if (user.isDriver() && !ownPlan(user, R.lng(s, "planId"))) continue;
            exceptions++;
        }
        add(items, "DELIVERY_EXCEPTION", "配送异常待处理", exceptions, "/plans");

        int total = items.stream().mapToInt(i -> R.int0(i, "count")).sum();
        return R.of("total", total, "items", items);
    }

    private boolean ownPlan(CurrentUser user, Long planId) {
        if (planId == null) return false;
        Map<String, Object> plan = mapper.planById(planId);
        return plan != null && Objects.equals(user.getDriverId(), R.lng(plan, "driverId"));
    }

    private boolean expiringSoon(String expiry, String today, String soon) {
        return expiry != null && expiry.compareTo(today) >= 0 && expiry.compareTo(soon) <= 0;
    }

    private void add(List<Map<String, Object>> items, String type, String title,
                     int count, String link) {
        if (count > 0) {
            items.add(R.of("type", type, "title", title, "count", count, "link", link));
        }
    }
}
