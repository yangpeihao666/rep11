package com.sky.tms.mapper;

import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

/**
 * demo profile 内存仓储：TmsMapper 的内存实现 + 相对日期种子（DemoSeed）。
 * 为什么存在：无 Oracle 时后端可冒烟启动、前端可联调、单测可当假 Mapper 用；
 * 服务层只依赖 TmsMapper 接口，Oracle 注解实现与本类可互换，业务代码零分支。
 * 数据重启即重置（种子重新生成），仅演示用途；返回行均为拷贝，防外部改动污染仓储。
 */
@Component
@Profile("demo")
public class InMemoryTmsMapper implements TmsMapper {

    private final Map<String, List<Map<String, Object>>> tables = new ConcurrentHashMap<>();
    private final AtomicLong idSeq = new AtomicLong(1000);

    /** Spring 装配用：带演示种子。 */
    public InMemoryTmsMapper() {
        this(true);
    }

    /** 单测用：seed=false 时空仓储，自行 insert 构造场景。 */
    public InMemoryTmsMapper(boolean seed) {
        if (seed) DemoSeed.populate(this);
    }

    // ---- 通用仓储原语（DemoSeed 与各表方法共用） ----
    List<Map<String, Object>> table(String name) {
        return tables.computeIfAbsent(name, k -> Collections.synchronizedList(new ArrayList<>()));
    }

    List<Map<String, Object>> all(String name) {
        List<Map<String, Object>> out = new ArrayList<>();
        for (Map<String, Object> row : table(name)) out.add(new LinkedHashMap<>(row));
        out.sort(Comparator.comparing(r -> ((Number) r.get("id")).longValue()));
        return out;
    }

    Map<String, Object> byId(String name, long id) {
        for (Map<String, Object> row : table(name)) {
            if (((Number) row.get("id")).longValue() == id) return new LinkedHashMap<>(row);
        }
        return null;
    }

    Map<String, Object> byField(String name, String field, Object value) {
        for (Map<String, Object> row : table(name)) {
            if (Objects.equals(row.get(field), value)) return new LinkedHashMap<>(row);
        }
        return null;
    }

    int insert(String name, Map<String, Object> m) {
        table(name).add(new LinkedHashMap<>(m));
        return 1;
    }

    int update(String name, Map<String, Object> m) {
        List<Map<String, Object>> rows = table(name);
        long id = ((Number) m.get("id")).longValue();
        for (int i = 0; i < rows.size(); i++) {
            if (((Number) rows.get(i).get("id")).longValue() == id) {
                rows.set(i, new LinkedHashMap<>(m));
                return 1;
            }
        }
        return 0;
    }

    int delete(String name, long id) {
        return table(name).removeIf(r -> ((Number) r.get("id")).longValue() == id) ? 1 : 0;
    }

    @Override public long nextId() { return idSeq.getAndIncrement(); }


    @Override public List<Map<String, Object>> listUser() { return all("User"); }
    @Override public Map<String, Object> userById(long id) { return byId("User", id); }
    @Override public int insertUser(Map<String, Object> m) { return insert("User", m); }
    @Override public int updateUser(Map<String, Object> m) { return update("User", m); }

    @Override public List<Map<String, Object>> listCenter() { return all("Center"); }
    @Override public Map<String, Object> centerById(long id) { return byId("Center", id); }
    @Override public int insertCenter(Map<String, Object> m) { return insert("Center", m); }
    @Override public int updateCenter(Map<String, Object> m) { return update("Center", m); }

    @Override public List<Map<String, Object>> listStore() { return all("Store"); }
    @Override public Map<String, Object> storeById(long id) { return byId("Store", id); }
    @Override public int insertStore(Map<String, Object> m) { return insert("Store", m); }
    @Override public int updateStore(Map<String, Object> m) { return update("Store", m); }

    @Override public List<Map<String, Object>> listVehicle() { return all("Vehicle"); }
    @Override public Map<String, Object> vehicleById(long id) { return byId("Vehicle", id); }
    @Override public int insertVehicle(Map<String, Object> m) { return insert("Vehicle", m); }
    @Override public int updateVehicle(Map<String, Object> m) { return update("Vehicle", m); }

    @Override public List<Map<String, Object>> listDriver() { return all("Driver"); }
    @Override public Map<String, Object> driverById(long id) { return byId("Driver", id); }
    @Override public int insertDriver(Map<String, Object> m) { return insert("Driver", m); }
    @Override public int updateDriver(Map<String, Object> m) { return update("Driver", m); }

    @Override public List<Map<String, Object>> listRouteTemplate() { return all("RouteTemplate"); }
    @Override public Map<String, Object> routeTemplateById(long id) { return byId("RouteTemplate", id); }
    @Override public int insertRouteTemplate(Map<String, Object> m) { return insert("RouteTemplate", m); }
    @Override public int updateRouteTemplate(Map<String, Object> m) { return update("RouteTemplate", m); }

    @Override public List<Map<String, Object>> listDeliveryOrder() { return all("DeliveryOrder"); }
    @Override public Map<String, Object> deliveryOrderById(long id) { return byId("DeliveryOrder", id); }
    @Override public int insertDeliveryOrder(Map<String, Object> m) { return insert("DeliveryOrder", m); }
    @Override public int updateDeliveryOrder(Map<String, Object> m) { return update("DeliveryOrder", m); }

    @Override public List<Map<String, Object>> listPlan() { return all("Plan"); }
    @Override public Map<String, Object> planById(long id) { return byId("Plan", id); }
    @Override public int insertPlan(Map<String, Object> m) { return insert("Plan", m); }
    @Override public int updatePlan(Map<String, Object> m) { return update("Plan", m); }

    @Override public List<Map<String, Object>> listPlanStop() { return all("PlanStop"); }
    @Override public Map<String, Object> planStopById(long id) { return byId("PlanStop", id); }
    @Override public int insertPlanStop(Map<String, Object> m) { return insert("PlanStop", m); }
    @Override public int updatePlanStop(Map<String, Object> m) { return update("PlanStop", m); }

    @Override public List<Map<String, Object>> listTemperatureLog() { return all("TemperatureLog"); }
    @Override public Map<String, Object> temperatureLogById(long id) { return byId("TemperatureLog", id); }
    @Override public int insertTemperatureLog(Map<String, Object> m) { return insert("TemperatureLog", m); }
    @Override public int updateTemperatureLog(Map<String, Object> m) { return update("TemperatureLog", m); }

    @Override public List<Map<String, Object>> listCost() { return all("Cost"); }
    @Override public Map<String, Object> costById(long id) { return byId("Cost", id); }
    @Override public int insertCost(Map<String, Object> m) { return insert("Cost", m); }
    @Override public int updateCost(Map<String, Object> m) { return update("Cost", m); }

    @Override public List<Map<String, Object>> listCostAllocation() { return all("CostAllocation"); }
    @Override public Map<String, Object> costAllocationById(long id) { return byId("CostAllocation", id); }
    @Override public int insertCostAllocation(Map<String, Object> m) { return insert("CostAllocation", m); }
    @Override public int updateCostAllocation(Map<String, Object> m) { return update("CostAllocation", m); }

    @Override public List<Map<String, Object>> listOutbox() { return all("Outbox"); }
    @Override public Map<String, Object> outboxById(long id) { return byId("Outbox", id); }
    @Override public int insertOutbox(Map<String, Object> m) { return insert("Outbox", m); }
    @Override public int updateOutbox(Map<String, Object> m) { return update("Outbox", m); }

    @Override public List<Map<String, Object>> listEventLog() { return all("EventLog"); }
    @Override public Map<String, Object> eventLogById(long id) { return byId("EventLog", id); }
    @Override public int insertEventLog(Map<String, Object> m) { return insert("EventLog", m); }
    @Override public int updateEventLog(Map<String, Object> m) { return update("EventLog", m); }
    @Override public int deleteEventLog(String eventId) {
        int before = table("EventLog").size();
        table("EventLog").removeIf(r -> eventId.equals(r.get("eventId")));
        return before - table("EventLog").size();
    }

    @Override public List<Map<String, Object>> listExceptionRow() { return all("ExceptionRow"); }
    @Override public Map<String, Object> exceptionRowById(long id) { return byId("ExceptionRow", id); }
    @Override public int insertExceptionRow(Map<String, Object> m) { return insert("ExceptionRow", m); }
    @Override public int updateExceptionRow(Map<String, Object> m) { return update("ExceptionRow", m); }

    // ---- 专用查询 ----
    @Override public Map<String, Object> userByUsername(String username) {
        return byField("User", "username", username);
    }
    @Override public int countByRole(String role) {
        int n = 0;
        for (Map<String, Object> u : table("User")) if (role.equals(u.get("role"))) n++;
        return n;
    }
    @Override public Map<String, Object> storeIdByCode(String code) {
        Map<String, Object> s = byField("Store", "code", code);
        if (s == null) return null;
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("id", s.get("id"));
        return out;
    }
    @Override public int deletePlanStop(long id) { return delete("PlanStop", id); }
    @Override public int deleteCostAllocationByPlan(long planId) {
        int before = table("CostAllocation").size();
        table("CostAllocation").removeIf(r -> ((Number) r.get("planId")).longValue() == planId);
        return before - table("CostAllocation").size();
    }
    @Override public List<Map<String, Object>> pendingOutbox() {
        List<Map<String, Object>> out = new ArrayList<>();
        for (Map<String, Object> row : all("Outbox")) {
            if ("PENDING".equals(row.get("status"))) out.add(row);
        }
        return out;
    }
    @Override public Map<String, Object> outboxByEventId(String eventId) {
        return byField("Outbox", "eventId", eventId);
    }
    @Override public Map<String, Object> eventLogByEventId(String eventId) {
        return byField("EventLog", "eventId", eventId);
    }
}
