package com.sky.tms.mapper;

import com.sky.tms.common.PasswordHasher;
import com.sky.tms.common.R;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

/**
 * demo 种子（相对日期，重启重置）：1 配送中心 / 8 门店 SH001..SH008 / 4 车辆 / 5 司机 /
 * 2 线路模板 / 昨日已完成计划（含签收、温度样本、成本关闭）/ 当日 8 张待排配送单。
 * 演示账号（上线必改，见 docs/schema.sql 同口径）：
 * admin/Admin@123456 管理员、dispatcher/Dispatch@123456 调度、
 * driver1/Driver@123456 司机（绑定 D001）、driver2/Driver@123456 司机（绑定 D002）、
 * readonly/Read@123456 只读。
 * 车检/驾照各留一个临期样本（+12 天/+20 天），供门户待办演示。
 */
final class DemoSeed {
    private DemoSeed() {}

    private static final DateTimeFormatter TS = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private static final byte[] SALT = "skytms-demo-salt".getBytes(StandardCharsets.UTF_8);

    static void populate(InMemoryTmsMapper m) {
        LocalDate today = LocalDate.now();
        LocalDate yesterday = today.minusDays(1);
        String now = LocalDateTime.now().format(TS);

        // ---- 用户（演示账号，上线必改） ----
        m.insertUser(R.of("id", 1L, "username", "admin",
                "passwordHash", PasswordHasher.hashWithSalt("Admin@123456", SALT),
                "name", "系统管理员", "role", "ADMIN", "driverId", null, "status", 1));
        m.insertUser(R.of("id", 2L, "username", "dispatcher",
                "passwordHash", PasswordHasher.hashWithSalt("Dispatch@123456", SALT),
                "name", "调度员小林", "role", "DISPATCHER", "driverId", null, "status", 1));
        m.insertUser(R.of("id", 3L, "username", "driver1",
                "passwordHash", PasswordHasher.hashWithSalt("Driver@123456", SALT),
                "name", "司机田中", "role", "DRIVER", "driverId", 11L, "status", 1));
        m.insertUser(R.of("id", 4L, "username", "driver2",
                "passwordHash", PasswordHasher.hashWithSalt("Driver@123456", SALT),
                "name", "司机佐藤", "role", "DRIVER", "driverId", 12L, "status", 1));
        m.insertUser(R.of("id", 5L, "username", "readonly",
                "passwordHash", PasswordHasher.hashWithSalt("Read@123456", SALT),
                "name", "只读访客", "role", "READONLY", "driverId", null, "status", 1));

        // ---- 配送中心与门店配送点（东京北区周边坐标演示） ----
        m.insertCenter(R.of("id", 31L, "code", "DC001", "name", "东京北配送中心",
                "address", "东京都北区赤羽台", "lat", bd("35.7200"), "lng", bd("139.7200"), "status", 1));
        store(m, 41, "SH001", "赤羽店", "35.7300", "139.7100", "07:00", "09:00", 20, "AMBIENT,CHILLED");
        store(m, 42, "SH002", "池袋店", "35.6900", "139.7000", "07:30", "09:30", 25, "AMBIENT,CHILLED,FROZEN");
        store(m, 43, "SH003", "王子店", "35.7600", "139.7400", "08:00", "10:00", 20, "AMBIENT,CHILLED");
        store(m, 44, "SH004", "上野店", "35.6600", "139.7600", "08:00", "10:30", 30, "AMBIENT,CHILLED,FROZEN");
        store(m, 45, "SH005", "板桥店", "35.7900", "139.7000", "07:00", "08:30", 15, "AMBIENT");
        store(m, 46, "SH006", "浅草店", "35.7000", "139.7800", "09:00", "11:00", 25, "CHILLED,FROZEN");
        store(m, 47, "SH007", "新宿店", "35.6400", "139.6900", "09:30", "11:30", 20, "AMBIENT,CHILLED");
        store(m, 48, "SH008", "练马店", "35.7500", "139.6600", "08:30", "10:30", 20, "AMBIENT,FROZEN");

        // ---- 车辆（温区舱能力不同；V4 车检临期供待办演示） ----
        vehicle(m, 21, "品川800あ1001", "冷冻冷藏车", 3000, "12", "AMBIENT,CHILLED,FROZEN",
                today.plusDays(180), today.plusDays(200));
        vehicle(m, 22, "品川800あ1002", "冷藏车", 2000, "9", "AMBIENT,CHILLED",
                today.plusDays(150), today.plusDays(170));
        vehicle(m, 23, "品川800あ1003", "冷冻冷藏车", 2500, "10", "AMBIENT,CHILLED,FROZEN",
                today.plusDays(210), today.plusDays(190));
        vehicle(m, 24, "品川800あ1004", "常温厢式车", 1500, "7", "AMBIENT",
                today.plusDays(12), today.plusDays(160));

        // ---- 司机（D005 驾照临期供待办演示） ----
        driver(m, 11, "D001", "田中健", "中型", today.plusDays(400), "自有车队");
        driver(m, 12, "D002", "佐藤亮", "中型", today.plusDays(500), "自有车队");
        driver(m, 13, "D003", "铃木翔", "准中型", today.plusDays(300), "自有车队");
        driver(m, 14, "D004", "高桥诚", "中型", today.plusDays(600), "合作车队");
        driver(m, 15, "D005", "渡边学", "准中型", today.plusDays(20), "合作车队");

        // ---- 线路模板 ----
        m.insertRouteTemplate(R.of("id", 51L, "code", "RT-NORTH", "name", "北线模板",
                "centerCode", "DC001", "storeCodes", "SH005,SH001,SH008,SH003",
                "vehicleType", "冷冻冷藏车", "departTime", "06:00", "status", 1));
        m.insertRouteTemplate(R.of("id", 52L, "code", "RT-SOUTH", "name", "南线模板",
                "centerCode", "DC001", "storeCodes", "SH002,SH007,SH004,SH006",
                "vehicleType", "冷冻冷藏车", "departTime", "06:30", "status", 1));

        // ---- 昨日已完成计划：签收/温度样本/成本关闭，报表有数可看 ----
        order(m, 61, "DO-" + yesterday + "-001", yesterday, "SH001", "ERP_INVENTORY", "SHIP-Y-001",
                120, 800, "3.2", "AMBIENT,CHILLED", "SIGNED", now);
        order(m, 62, "DO-" + yesterday + "-002", yesterday, "SH003", "REQUISITION", "REQ-Y-002",
                90, 650, "2.6", "AMBIENT,CHILLED", "PARTIAL", now);
        m.insertPlan(R.of("id", 71L, "planNo", "PLN-" + yesterday + "-001",
                "deliveryDate", yesterday.toString(), "centerCode", "DC001",
                "vehicleId", 21L, "driverId", 11L, "status", "COST_CLOSED",
                "totalDistanceKm", bd("18.40"), "totalWeightKg", bd("1450"),
                "totalVolume", bd("5.8"), "loadRate", bd("0.48"), "departTime", "06:00",
                "sealNo", "SEAL-Y-001",
                "departedAt", yesterday + " 06:05:00", "completedAt", yesterday + " 08:40:00",
                "createdAt", yesterday + " 05:30:00"));
        stop(m, 81, 71, 61, "SH001", 1, "07:10", "3.10", "SIGNED",
                yesterday + " 07:08:00", yesterday + " 07:28:00", 120, 0, 0, "店长山田");
        stop(m, 82, 71, 62, "SH003", 2, "08:05", "6.20", "PARTIAL",
                yesterday + " 08:02:00", yesterday + " 08:22:00", 87, 2, 1, "副店长中村");
        temp(m, 101, 71, 81, "CHILLED", "3.4", "0", "5", 0, yesterday + " 06:30:00");
        temp(m, 102, 71, 81, "CHILLED", "6.2", "0", "5", 1, yesterday + " 07:00:00"); // 超温样本
        temp(m, 103, 71, 82, "AMBIENT", "18.5", "5", "30", 0, yesterday + " 08:00:00");
        m.insertCost(R.of("id", 91L, "planId", 71L, "distanceKm", bd("18.40"),
                "fuelLiters", bd("3.31"), "fuelCost", bd("24.83"), "tollCost", bd("11.04"),
                "driverHours", bd("2.58"), "driverCost", bd("116.10"),
                "totalCost", bd("151.97"), "status", "CLOSED",
                "closedAt", yesterday + " 09:00:00"));
        m.insertCostAllocation(R.of("id", 92L, "costId", 91L, "planId", 71L, "storeCode", "SH001",
                "weightKg", bd("800"), "ratio", bd("0.5517"), "amount", bd("83.85")));
        m.insertCostAllocation(R.of("id", 93L, "costId", 91L, "planId", 71L, "storeCode", "SH003",
                "weightKg", bd("650"), "ratio", bd("0.4483"), "amount", bd("68.12")));

        // ---- 当日待排配送单（8 门店各一单，生成计划演示入口） ----
        order(m, 111, "DO-" + today + "-001", today, "SH001", "ERP_INVENTORY", "SHIP-T-001",
                120, 800, "3.2", "AMBIENT,CHILLED", "PENDING", now);
        order(m, 112, "DO-" + today + "-002", today, "SH002", "ERP_INVENTORY", "SHIP-T-002",
                180, 1200, "4.8", "AMBIENT,CHILLED,FROZEN", "PENDING", now);
        order(m, 113, "DO-" + today + "-003", today, "SH003", "REQUISITION", "REQ-T-003",
                90, 650, "2.6", "AMBIENT,CHILLED", "PENDING", now);
        order(m, 114, "DO-" + today + "-004", today, "SH004", "ERP_INVENTORY", "SHIP-T-004",
                220, 1500, "6.0", "AMBIENT,CHILLED,FROZEN", "PENDING", now);
        order(m, 115, "DO-" + today + "-005", today, "SH005", "REQUISITION", "REQ-T-005",
                60, 400, "1.6", "AMBIENT", "PENDING", now);
        order(m, 116, "DO-" + today + "-006", today, "SH006", "ERP_INVENTORY", "SHIP-T-006",
                130, 900, "3.6", "CHILLED,FROZEN", "PENDING", now);
        order(m, 117, "DO-" + today + "-007", today, "SH007", "REQUISITION", "REQ-T-007",
                100, 700, "2.8", "AMBIENT,CHILLED", "PENDING", now);
        order(m, 118, "DO-" + today + "-008", today, "SH008", "ERP_INVENTORY", "SHIP-T-008",
                110, 850, "3.4", "AMBIENT,FROZEN", "PENDING", now);
    }

    private static BigDecimal bd(String v) { return new BigDecimal(v); }

    private static void store(InMemoryTmsMapper m, long id, String code, String name,
                              String lat, String lng, String ws, String we, int unload, String zones) {
        m.insertStore(R.of("id", id, "code", code, "name", name, "address", "东京都（演示）",
                "lat", bd(lat), "lng", bd(lng), "windowStart", ws, "windowEnd", we,
                "unloadMinutes", unload, "zones", zones, "status", 1));
    }

    private static void vehicle(InMemoryTmsMapper m, long id, String plate, String type,
                                int capKg, String capVol, String zones,
                                LocalDate inspection, LocalDate insurance) {
        m.insertVehicle(R.of("id", id, "plateNo", plate, "vehicleType", type,
                "capacityKg", capKg, "capacityVolume", bd(capVol), "zones", zones,
                "inspectionExpiry", inspection.toString(), "insuranceExpiry", insurance.toString(),
                "status", "AVAILABLE"));
    }

    private static void driver(InMemoryTmsMapper m, long id, String code, String name,
                               String license, LocalDate expiry, String fleet) {
        m.insertDriver(R.of("id", id, "code", code, "name", name, "licenseLevel", license,
                "licenseExpiry", expiry.toString(), "fleet", fleet,
                "phone", "090-0000-000" + (id - 10), "status", "AVAILABLE"));
    }

    private static void order(InMemoryTmsMapper m, long id, String orderNo, LocalDate date,
                              String storeCode, String source, String sourceRef, int qty,
                              int weightKg, String volume, String zones, String status, String now) {
        m.insertDeliveryOrder(R.of("id", id, "orderNo", orderNo, "deliveryDate", date.toString(),
                "storeCode", storeCode, "centerCode", "DC001", "source", source,
                "sourceRef", sourceRef, "totalQty", qty, "totalWeightKg", weightKg,
                "totalVolume", bd(volume), "zones", zones, "status", status, "createdAt", now));
    }

    private static void stop(InMemoryTmsMapper m, long id, long planId, long orderId,
                             String storeCode, int seq, String eta, String legKm, String status,
                             String arrivedAt, String signedAt, int received, int damaged,
                             int rejected, String signer) {
        m.insertPlanStop(R.of("id", id, "planId", planId, "orderId", orderId, "storeCode", storeCode,
                "seq", seq, "eta", eta, "distanceFromPrevKm", bd(legKm), "status", status,
                "arrivedAt", arrivedAt, "signedAt", signedAt, "receivedQty", received,
                "damagedQty", damaged, "rejectedQty", rejected, "signer", signer,
                "exceptionType", null, "exceptionNote", null));
    }

    private static void temp(InMemoryTmsMapper m, long id, long planId, long taskId, String zone,
                             String temp, String min, String max, int alarm, String recordedAt) {
        m.insertTemperatureLog(R.of("id", id, "planId", planId, "taskId", taskId, "zone", zone,
                "temp", bd(temp), "thresholdMin", bd(min), "thresholdMax", bd(max), "alarm", alarm,
                "recordedAt", recordedAt, "recordedBy", "driver1"));
    }
}
