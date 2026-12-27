package com.sky.tms.mapper;

import org.apache.ibatis.annotations.*;

import java.util.List;
import java.util.Map;

/**
 * 物流配送注解式 Mapper（单接口聚合各表 CRUD + 专用查询，同 HR 口径）。
 * 行以 Map<String,Object> 返回，列别名即 API camelCase 字段名，服务层经 R 工具取数；
 * 日期列 TO_CHAR 成 yyyy-MM-dd / yyyy-MM-dd HH:mm:ss 字符串与前端契约直对。id 统一取 seq_tms_id。
 * demo profile 时本接口由 InMemoryTmsMapper 内存实现（注解被忽略），服务层代码不变。
 * 列表查询全表返回、服务层过滤聚合（演示规模；生产应按日期/计划加 WHERE 与索引）。
 */
public interface TmsMapper {

    @Select("SELECT seq_tms_id.NEXTVAL FROM DUAL")
    long nextId();


    @Select("SELECT id AS \"id\", username AS \"username\", password_hash AS \"passwordHash\", name AS \"name\", role AS \"role\", driver_id AS \"driverId\", status AS \"status\" FROM tms_user ORDER BY id")
    List<Map<String, Object>> listUser();
    @Select("SELECT id AS \"id\", username AS \"username\", password_hash AS \"passwordHash\", name AS \"name\", role AS \"role\", driver_id AS \"driverId\", status AS \"status\" FROM tms_user WHERE id=#{id}")
    Map<String, Object> userById(@Param("id") long id);
    @Insert("INSERT INTO tms_user (id, username, password_hash, name, role, driver_id, status) VALUES (#{m.id}, #{m.username}, #{m.passwordHash}, #{m.name}, #{m.role}, #{m.driverId}, #{m.status})")
    int insertUser(@Param("m") Map<String, Object> m);
    @Update("UPDATE tms_user SET username=#{m.username}, password_hash=#{m.passwordHash}, name=#{m.name}, role=#{m.role}, driver_id=#{m.driverId}, status=#{m.status} WHERE id=#{m.id}")
    int updateUser(@Param("m") Map<String, Object> m);


    @Select("SELECT id AS \"id\", code AS \"code\", name AS \"name\", address AS \"address\", lat AS \"lat\", lng AS \"lng\", status AS \"status\" FROM tms_center ORDER BY id")
    List<Map<String, Object>> listCenter();
    @Select("SELECT id AS \"id\", code AS \"code\", name AS \"name\", address AS \"address\", lat AS \"lat\", lng AS \"lng\", status AS \"status\" FROM tms_center WHERE id=#{id}")
    Map<String, Object> centerById(@Param("id") long id);
    @Insert("INSERT INTO tms_center (id, code, name, address, lat, lng, status) VALUES (#{m.id}, #{m.code}, #{m.name}, #{m.address}, #{m.lat}, #{m.lng}, #{m.status})")
    int insertCenter(@Param("m") Map<String, Object> m);
    @Update("UPDATE tms_center SET code=#{m.code}, name=#{m.name}, address=#{m.address}, lat=#{m.lat}, lng=#{m.lng}, status=#{m.status} WHERE id=#{m.id}")
    int updateCenter(@Param("m") Map<String, Object> m);


    @Select("SELECT id AS \"id\", code AS \"code\", name AS \"name\", address AS \"address\", lat AS \"lat\", lng AS \"lng\", window_start AS \"windowStart\", window_end AS \"windowEnd\", unload_minutes AS \"unloadMinutes\", zones AS \"zones\", status AS \"status\" FROM tms_store_point ORDER BY id")
    List<Map<String, Object>> listStore();
    @Select("SELECT id AS \"id\", code AS \"code\", name AS \"name\", address AS \"address\", lat AS \"lat\", lng AS \"lng\", window_start AS \"windowStart\", window_end AS \"windowEnd\", unload_minutes AS \"unloadMinutes\", zones AS \"zones\", status AS \"status\" FROM tms_store_point WHERE id=#{id}")
    Map<String, Object> storeById(@Param("id") long id);
    @Insert("INSERT INTO tms_store_point (id, code, name, address, lat, lng, window_start, window_end, unload_minutes, zones, status) VALUES (#{m.id}, #{m.code}, #{m.name}, #{m.address}, #{m.lat}, #{m.lng}, #{m.windowStart}, #{m.windowEnd}, #{m.unloadMinutes}, #{m.zones}, #{m.status})")
    int insertStore(@Param("m") Map<String, Object> m);
    @Update("UPDATE tms_store_point SET code=#{m.code}, name=#{m.name}, address=#{m.address}, lat=#{m.lat}, lng=#{m.lng}, window_start=#{m.windowStart}, window_end=#{m.windowEnd}, unload_minutes=#{m.unloadMinutes}, zones=#{m.zones}, status=#{m.status} WHERE id=#{m.id}")
    int updateStore(@Param("m") Map<String, Object> m);


    @Select("SELECT id AS \"id\", plate_no AS \"plateNo\", vehicle_type AS \"vehicleType\", capacity_kg AS \"capacityKg\", capacity_volume AS \"capacityVolume\", zones AS \"zones\", TO_CHAR(inspection_expiry,'YYYY-MM-DD') AS \"inspectionExpiry\", TO_CHAR(insurance_expiry,'YYYY-MM-DD') AS \"insuranceExpiry\", status AS \"status\" FROM tms_vehicle ORDER BY id")
    List<Map<String, Object>> listVehicle();
    @Select("SELECT id AS \"id\", plate_no AS \"plateNo\", vehicle_type AS \"vehicleType\", capacity_kg AS \"capacityKg\", capacity_volume AS \"capacityVolume\", zones AS \"zones\", TO_CHAR(inspection_expiry,'YYYY-MM-DD') AS \"inspectionExpiry\", TO_CHAR(insurance_expiry,'YYYY-MM-DD') AS \"insuranceExpiry\", status AS \"status\" FROM tms_vehicle WHERE id=#{id}")
    Map<String, Object> vehicleById(@Param("id") long id);
    @Insert("INSERT INTO tms_vehicle (id, plate_no, vehicle_type, capacity_kg, capacity_volume, zones, inspection_expiry, insurance_expiry, status) VALUES (#{m.id}, #{m.plateNo}, #{m.vehicleType}, #{m.capacityKg}, #{m.capacityVolume}, #{m.zones}, TO_DATE(#{m.inspectionExpiry},'YYYY-MM-DD'), TO_DATE(#{m.insuranceExpiry},'YYYY-MM-DD'), #{m.status})")
    int insertVehicle(@Param("m") Map<String, Object> m);
    @Update("UPDATE tms_vehicle SET plate_no=#{m.plateNo}, vehicle_type=#{m.vehicleType}, capacity_kg=#{m.capacityKg}, capacity_volume=#{m.capacityVolume}, zones=#{m.zones}, inspection_expiry=TO_DATE(#{m.inspectionExpiry},'YYYY-MM-DD'), insurance_expiry=TO_DATE(#{m.insuranceExpiry},'YYYY-MM-DD'), status=#{m.status} WHERE id=#{m.id}")
    int updateVehicle(@Param("m") Map<String, Object> m);


    @Select("SELECT id AS \"id\", code AS \"code\", name AS \"name\", license_level AS \"licenseLevel\", TO_CHAR(license_expiry,'YYYY-MM-DD') AS \"licenseExpiry\", fleet AS \"fleet\", phone AS \"phone\", status AS \"status\" FROM tms_driver ORDER BY id")
    List<Map<String, Object>> listDriver();
    @Select("SELECT id AS \"id\", code AS \"code\", name AS \"name\", license_level AS \"licenseLevel\", TO_CHAR(license_expiry,'YYYY-MM-DD') AS \"licenseExpiry\", fleet AS \"fleet\", phone AS \"phone\", status AS \"status\" FROM tms_driver WHERE id=#{id}")
    Map<String, Object> driverById(@Param("id") long id);
    @Insert("INSERT INTO tms_driver (id, code, name, license_level, license_expiry, fleet, phone, status) VALUES (#{m.id}, #{m.code}, #{m.name}, #{m.licenseLevel}, TO_DATE(#{m.licenseExpiry},'YYYY-MM-DD'), #{m.fleet}, #{m.phone}, #{m.status})")
    int insertDriver(@Param("m") Map<String, Object> m);
    @Update("UPDATE tms_driver SET code=#{m.code}, name=#{m.name}, license_level=#{m.licenseLevel}, license_expiry=TO_DATE(#{m.licenseExpiry},'YYYY-MM-DD'), fleet=#{m.fleet}, phone=#{m.phone}, status=#{m.status} WHERE id=#{m.id}")
    int updateDriver(@Param("m") Map<String, Object> m);


    @Select("SELECT id AS \"id\", code AS \"code\", name AS \"name\", center_code AS \"centerCode\", store_codes AS \"storeCodes\", vehicle_type AS \"vehicleType\", depart_time AS \"departTime\", status AS \"status\" FROM tms_route_template ORDER BY id")
    List<Map<String, Object>> listRouteTemplate();
    @Select("SELECT id AS \"id\", code AS \"code\", name AS \"name\", center_code AS \"centerCode\", store_codes AS \"storeCodes\", vehicle_type AS \"vehicleType\", depart_time AS \"departTime\", status AS \"status\" FROM tms_route_template WHERE id=#{id}")
    Map<String, Object> routeTemplateById(@Param("id") long id);
    @Insert("INSERT INTO tms_route_template (id, code, name, center_code, store_codes, vehicle_type, depart_time, status) VALUES (#{m.id}, #{m.code}, #{m.name}, #{m.centerCode}, #{m.storeCodes}, #{m.vehicleType}, #{m.departTime}, #{m.status})")
    int insertRouteTemplate(@Param("m") Map<String, Object> m);
    @Update("UPDATE tms_route_template SET code=#{m.code}, name=#{m.name}, center_code=#{m.centerCode}, store_codes=#{m.storeCodes}, vehicle_type=#{m.vehicleType}, depart_time=#{m.departTime}, status=#{m.status} WHERE id=#{m.id}")
    int updateRouteTemplate(@Param("m") Map<String, Object> m);


    @Select("SELECT id AS \"id\", order_no AS \"orderNo\", TO_CHAR(delivery_date,'YYYY-MM-DD') AS \"deliveryDate\", store_code AS \"storeCode\", center_code AS \"centerCode\", source AS \"source\", source_ref AS \"sourceRef\", requisition_number AS \"requisitionNumber\", total_qty AS \"totalQty\", total_weight_kg AS \"totalWeightKg\", total_volume AS \"totalVolume\", zones AS \"zones\", status AS \"status\", TO_CHAR(created_at,'YYYY-MM-DD HH24:MI:SS') AS \"createdAt\" FROM tms_delivery_order ORDER BY id")
    List<Map<String, Object>> listDeliveryOrder();
    @Select("SELECT id AS \"id\", order_no AS \"orderNo\", TO_CHAR(delivery_date,'YYYY-MM-DD') AS \"deliveryDate\", store_code AS \"storeCode\", center_code AS \"centerCode\", source AS \"source\", source_ref AS \"sourceRef\", requisition_number AS \"requisitionNumber\", total_qty AS \"totalQty\", total_weight_kg AS \"totalWeightKg\", total_volume AS \"totalVolume\", zones AS \"zones\", status AS \"status\", TO_CHAR(created_at,'YYYY-MM-DD HH24:MI:SS') AS \"createdAt\" FROM tms_delivery_order WHERE id=#{id}")
    Map<String, Object> deliveryOrderById(@Param("id") long id);
    @Insert("INSERT INTO tms_delivery_order (id, order_no, delivery_date, store_code, center_code, source, source_ref, requisition_number, total_qty, total_weight_kg, total_volume, zones, status, created_at) VALUES (#{m.id}, #{m.orderNo}, TO_DATE(#{m.deliveryDate},'YYYY-MM-DD'), #{m.storeCode}, #{m.centerCode}, #{m.source}, #{m.sourceRef}, #{m.requisitionNumber}, #{m.totalQty}, #{m.totalWeightKg}, #{m.totalVolume}, #{m.zones}, #{m.status}, TO_TIMESTAMP(#{m.createdAt},'YYYY-MM-DD HH24:MI:SS'))")
    int insertDeliveryOrder(@Param("m") Map<String, Object> m);
    @Update("UPDATE tms_delivery_order SET order_no=#{m.orderNo}, delivery_date=TO_DATE(#{m.deliveryDate},'YYYY-MM-DD'), store_code=#{m.storeCode}, center_code=#{m.centerCode}, source=#{m.source}, source_ref=#{m.sourceRef}, requisition_number=#{m.requisitionNumber}, total_qty=#{m.totalQty}, total_weight_kg=#{m.totalWeightKg}, total_volume=#{m.totalVolume}, zones=#{m.zones}, status=#{m.status}, created_at=TO_TIMESTAMP(#{m.createdAt},'YYYY-MM-DD HH24:MI:SS') WHERE id=#{m.id}")
    int updateDeliveryOrder(@Param("m") Map<String, Object> m);


    @Select("SELECT id AS \"id\", plan_no AS \"planNo\", TO_CHAR(delivery_date,'YYYY-MM-DD') AS \"deliveryDate\", center_code AS \"centerCode\", vehicle_id AS \"vehicleId\", driver_id AS \"driverId\", status AS \"status\", total_distance_km AS \"totalDistanceKm\", total_weight_kg AS \"totalWeightKg\", total_volume AS \"totalVolume\", load_rate AS \"loadRate\", depart_time AS \"departTime\", seal_no AS \"sealNo\", TO_CHAR(departed_at,'YYYY-MM-DD HH24:MI:SS') AS \"departedAt\", TO_CHAR(completed_at,'YYYY-MM-DD HH24:MI:SS') AS \"completedAt\", TO_CHAR(created_at,'YYYY-MM-DD HH24:MI:SS') AS \"createdAt\" FROM tms_plan ORDER BY id")
    List<Map<String, Object>> listPlan();
    @Select("SELECT id AS \"id\", plan_no AS \"planNo\", TO_CHAR(delivery_date,'YYYY-MM-DD') AS \"deliveryDate\", center_code AS \"centerCode\", vehicle_id AS \"vehicleId\", driver_id AS \"driverId\", status AS \"status\", total_distance_km AS \"totalDistanceKm\", total_weight_kg AS \"totalWeightKg\", total_volume AS \"totalVolume\", load_rate AS \"loadRate\", depart_time AS \"departTime\", seal_no AS \"sealNo\", TO_CHAR(departed_at,'YYYY-MM-DD HH24:MI:SS') AS \"departedAt\", TO_CHAR(completed_at,'YYYY-MM-DD HH24:MI:SS') AS \"completedAt\", TO_CHAR(created_at,'YYYY-MM-DD HH24:MI:SS') AS \"createdAt\" FROM tms_plan WHERE id=#{id}")
    Map<String, Object> planById(@Param("id") long id);
    @Insert("INSERT INTO tms_plan (id, plan_no, delivery_date, center_code, vehicle_id, driver_id, status, total_distance_km, total_weight_kg, total_volume, load_rate, depart_time, seal_no, departed_at, completed_at, created_at) VALUES (#{m.id}, #{m.planNo}, TO_DATE(#{m.deliveryDate},'YYYY-MM-DD'), #{m.centerCode}, #{m.vehicleId}, #{m.driverId}, #{m.status}, #{m.totalDistanceKm}, #{m.totalWeightKg}, #{m.totalVolume}, #{m.loadRate}, #{m.departTime}, #{m.sealNo}, TO_TIMESTAMP(#{m.departedAt},'YYYY-MM-DD HH24:MI:SS'), TO_TIMESTAMP(#{m.completedAt},'YYYY-MM-DD HH24:MI:SS'), TO_TIMESTAMP(#{m.createdAt},'YYYY-MM-DD HH24:MI:SS'))")
    int insertPlan(@Param("m") Map<String, Object> m);
    @Update("UPDATE tms_plan SET plan_no=#{m.planNo}, delivery_date=TO_DATE(#{m.deliveryDate},'YYYY-MM-DD'), center_code=#{m.centerCode}, vehicle_id=#{m.vehicleId}, driver_id=#{m.driverId}, status=#{m.status}, total_distance_km=#{m.totalDistanceKm}, total_weight_kg=#{m.totalWeightKg}, total_volume=#{m.totalVolume}, load_rate=#{m.loadRate}, depart_time=#{m.departTime}, seal_no=#{m.sealNo}, departed_at=TO_TIMESTAMP(#{m.departedAt},'YYYY-MM-DD HH24:MI:SS'), completed_at=TO_TIMESTAMP(#{m.completedAt},'YYYY-MM-DD HH24:MI:SS'), created_at=TO_TIMESTAMP(#{m.createdAt},'YYYY-MM-DD HH24:MI:SS') WHERE id=#{m.id}")
    int updatePlan(@Param("m") Map<String, Object> m);


    @Select("SELECT id AS \"id\", plan_id AS \"planId\", order_id AS \"orderId\", store_code AS \"storeCode\", seq AS \"seq\", eta AS \"eta\", distance_from_prev_km AS \"distanceFromPrevKm\", status AS \"status\", TO_CHAR(arrived_at,'YYYY-MM-DD HH24:MI:SS') AS \"arrivedAt\", TO_CHAR(signed_at,'YYYY-MM-DD HH24:MI:SS') AS \"signedAt\", received_qty AS \"receivedQty\", damaged_qty AS \"damagedQty\", rejected_qty AS \"rejectedQty\", signer AS \"signer\", exception_type AS \"exceptionType\", exception_note AS \"exceptionNote\" FROM tms_plan_stop ORDER BY id")
    List<Map<String, Object>> listPlanStop();
    @Select("SELECT id AS \"id\", plan_id AS \"planId\", order_id AS \"orderId\", store_code AS \"storeCode\", seq AS \"seq\", eta AS \"eta\", distance_from_prev_km AS \"distanceFromPrevKm\", status AS \"status\", TO_CHAR(arrived_at,'YYYY-MM-DD HH24:MI:SS') AS \"arrivedAt\", TO_CHAR(signed_at,'YYYY-MM-DD HH24:MI:SS') AS \"signedAt\", received_qty AS \"receivedQty\", damaged_qty AS \"damagedQty\", rejected_qty AS \"rejectedQty\", signer AS \"signer\", exception_type AS \"exceptionType\", exception_note AS \"exceptionNote\" FROM tms_plan_stop WHERE id=#{id}")
    Map<String, Object> planStopById(@Param("id") long id);
    @Insert("INSERT INTO tms_plan_stop (id, plan_id, order_id, store_code, seq, eta, distance_from_prev_km, status, arrived_at, signed_at, received_qty, damaged_qty, rejected_qty, signer, exception_type, exception_note) VALUES (#{m.id}, #{m.planId}, #{m.orderId}, #{m.storeCode}, #{m.seq}, #{m.eta}, #{m.distanceFromPrevKm}, #{m.status}, TO_TIMESTAMP(#{m.arrivedAt},'YYYY-MM-DD HH24:MI:SS'), TO_TIMESTAMP(#{m.signedAt},'YYYY-MM-DD HH24:MI:SS'), #{m.receivedQty}, #{m.damagedQty}, #{m.rejectedQty}, #{m.signer}, #{m.exceptionType}, #{m.exceptionNote})")
    int insertPlanStop(@Param("m") Map<String, Object> m);
    @Update("UPDATE tms_plan_stop SET plan_id=#{m.planId}, order_id=#{m.orderId}, store_code=#{m.storeCode}, seq=#{m.seq}, eta=#{m.eta}, distance_from_prev_km=#{m.distanceFromPrevKm}, status=#{m.status}, arrived_at=TO_TIMESTAMP(#{m.arrivedAt},'YYYY-MM-DD HH24:MI:SS'), signed_at=TO_TIMESTAMP(#{m.signedAt},'YYYY-MM-DD HH24:MI:SS'), received_qty=#{m.receivedQty}, damaged_qty=#{m.damagedQty}, rejected_qty=#{m.rejectedQty}, signer=#{m.signer}, exception_type=#{m.exceptionType}, exception_note=#{m.exceptionNote} WHERE id=#{m.id}")
    int updatePlanStop(@Param("m") Map<String, Object> m);


    @Select("SELECT id AS \"id\", plan_id AS \"planId\", task_id AS \"taskId\", zone AS \"zone\", temp AS \"temp\", threshold_min AS \"thresholdMin\", threshold_max AS \"thresholdMax\", alarm AS \"alarm\", TO_CHAR(recorded_at,'YYYY-MM-DD HH24:MI:SS') AS \"recordedAt\", recorded_by AS \"recordedBy\" FROM tms_temperature_log ORDER BY id")
    List<Map<String, Object>> listTemperatureLog();
    @Select("SELECT id AS \"id\", plan_id AS \"planId\", task_id AS \"taskId\", zone AS \"zone\", temp AS \"temp\", threshold_min AS \"thresholdMin\", threshold_max AS \"thresholdMax\", alarm AS \"alarm\", TO_CHAR(recorded_at,'YYYY-MM-DD HH24:MI:SS') AS \"recordedAt\", recorded_by AS \"recordedBy\" FROM tms_temperature_log WHERE id=#{id}")
    Map<String, Object> temperatureLogById(@Param("id") long id);
    @Insert("INSERT INTO tms_temperature_log (id, plan_id, task_id, zone, temp, threshold_min, threshold_max, alarm, recorded_at, recorded_by) VALUES (#{m.id}, #{m.planId}, #{m.taskId}, #{m.zone}, #{m.temp}, #{m.thresholdMin}, #{m.thresholdMax}, #{m.alarm}, TO_TIMESTAMP(#{m.recordedAt},'YYYY-MM-DD HH24:MI:SS'), #{m.recordedBy})")
    int insertTemperatureLog(@Param("m") Map<String, Object> m);
    @Update("UPDATE tms_temperature_log SET plan_id=#{m.planId}, task_id=#{m.taskId}, zone=#{m.zone}, temp=#{m.temp}, threshold_min=#{m.thresholdMin}, threshold_max=#{m.thresholdMax}, alarm=#{m.alarm}, recorded_at=TO_TIMESTAMP(#{m.recordedAt},'YYYY-MM-DD HH24:MI:SS'), recorded_by=#{m.recordedBy} WHERE id=#{m.id}")
    int updateTemperatureLog(@Param("m") Map<String, Object> m);


    @Select("SELECT id AS \"id\", plan_id AS \"planId\", distance_km AS \"distanceKm\", fuel_liters AS \"fuelLiters\", fuel_cost AS \"fuelCost\", toll_cost AS \"tollCost\", driver_hours AS \"driverHours\", driver_cost AS \"driverCost\", total_cost AS \"totalCost\", status AS \"status\", TO_CHAR(closed_at,'YYYY-MM-DD HH24:MI:SS') AS \"closedAt\" FROM tms_delivery_cost ORDER BY id")
    List<Map<String, Object>> listCost();
    @Select("SELECT id AS \"id\", plan_id AS \"planId\", distance_km AS \"distanceKm\", fuel_liters AS \"fuelLiters\", fuel_cost AS \"fuelCost\", toll_cost AS \"tollCost\", driver_hours AS \"driverHours\", driver_cost AS \"driverCost\", total_cost AS \"totalCost\", status AS \"status\", TO_CHAR(closed_at,'YYYY-MM-DD HH24:MI:SS') AS \"closedAt\" FROM tms_delivery_cost WHERE id=#{id}")
    Map<String, Object> costById(@Param("id") long id);
    @Insert("INSERT INTO tms_delivery_cost (id, plan_id, distance_km, fuel_liters, fuel_cost, toll_cost, driver_hours, driver_cost, total_cost, status, closed_at) VALUES (#{m.id}, #{m.planId}, #{m.distanceKm}, #{m.fuelLiters}, #{m.fuelCost}, #{m.tollCost}, #{m.driverHours}, #{m.driverCost}, #{m.totalCost}, #{m.status}, TO_TIMESTAMP(#{m.closedAt},'YYYY-MM-DD HH24:MI:SS'))")
    int insertCost(@Param("m") Map<String, Object> m);
    @Update("UPDATE tms_delivery_cost SET plan_id=#{m.planId}, distance_km=#{m.distanceKm}, fuel_liters=#{m.fuelLiters}, fuel_cost=#{m.fuelCost}, toll_cost=#{m.tollCost}, driver_hours=#{m.driverHours}, driver_cost=#{m.driverCost}, total_cost=#{m.totalCost}, status=#{m.status}, closed_at=TO_TIMESTAMP(#{m.closedAt},'YYYY-MM-DD HH24:MI:SS') WHERE id=#{m.id}")
    int updateCost(@Param("m") Map<String, Object> m);


    @Select("SELECT id AS \"id\", cost_id AS \"costId\", plan_id AS \"planId\", store_code AS \"storeCode\", weight_kg AS \"weightKg\", ratio AS \"ratio\", amount AS \"amount\" FROM tms_cost_allocation ORDER BY id")
    List<Map<String, Object>> listCostAllocation();
    @Select("SELECT id AS \"id\", cost_id AS \"costId\", plan_id AS \"planId\", store_code AS \"storeCode\", weight_kg AS \"weightKg\", ratio AS \"ratio\", amount AS \"amount\" FROM tms_cost_allocation WHERE id=#{id}")
    Map<String, Object> costAllocationById(@Param("id") long id);
    @Insert("INSERT INTO tms_cost_allocation (id, cost_id, plan_id, store_code, weight_kg, ratio, amount) VALUES (#{m.id}, #{m.costId}, #{m.planId}, #{m.storeCode}, #{m.weightKg}, #{m.ratio}, #{m.amount})")
    int insertCostAllocation(@Param("m") Map<String, Object> m);
    @Update("UPDATE tms_cost_allocation SET cost_id=#{m.costId}, plan_id=#{m.planId}, store_code=#{m.storeCode}, weight_kg=#{m.weightKg}, ratio=#{m.ratio}, amount=#{m.amount} WHERE id=#{m.id}")
    int updateCostAllocation(@Param("m") Map<String, Object> m);


    @Select("SELECT id AS \"id\", event_id AS \"eventId\", topic AS \"topic\", event_type AS \"eventType\", aggregate_id AS \"aggregateId\", payload_json AS \"payloadJson\", status AS \"status\", attempts AS \"attempts\", TO_CHAR(created_at,'YYYY-MM-DD HH24:MI:SS') AS \"createdAt\", TO_CHAR(sent_at,'YYYY-MM-DD HH24:MI:SS') AS \"sentAt\" FROM tms_outbox ORDER BY id")
    List<Map<String, Object>> listOutbox();
    @Select("SELECT id AS \"id\", event_id AS \"eventId\", topic AS \"topic\", event_type AS \"eventType\", aggregate_id AS \"aggregateId\", payload_json AS \"payloadJson\", status AS \"status\", attempts AS \"attempts\", TO_CHAR(created_at,'YYYY-MM-DD HH24:MI:SS') AS \"createdAt\", TO_CHAR(sent_at,'YYYY-MM-DD HH24:MI:SS') AS \"sentAt\" FROM tms_outbox WHERE id=#{id}")
    Map<String, Object> outboxById(@Param("id") long id);
    @Insert("INSERT INTO tms_outbox (id, event_id, topic, event_type, aggregate_id, payload_json, status, attempts, created_at, sent_at) VALUES (#{m.id}, #{m.eventId}, #{m.topic}, #{m.eventType}, #{m.aggregateId}, #{m.payloadJson}, #{m.status}, #{m.attempts}, TO_TIMESTAMP(#{m.createdAt},'YYYY-MM-DD HH24:MI:SS'), TO_TIMESTAMP(#{m.sentAt},'YYYY-MM-DD HH24:MI:SS'))")
    int insertOutbox(@Param("m") Map<String, Object> m);
    @Update("UPDATE tms_outbox SET event_id=#{m.eventId}, topic=#{m.topic}, event_type=#{m.eventType}, aggregate_id=#{m.aggregateId}, payload_json=#{m.payloadJson}, status=#{m.status}, attempts=#{m.attempts}, created_at=TO_TIMESTAMP(#{m.createdAt},'YYYY-MM-DD HH24:MI:SS'), sent_at=TO_TIMESTAMP(#{m.sentAt},'YYYY-MM-DD HH24:MI:SS') WHERE id=#{m.id}")
    int updateOutbox(@Param("m") Map<String, Object> m);


    @Select("SELECT id AS \"id\", event_id AS \"eventId\", topic AS \"topic\", event_type AS \"eventType\", payload_json AS \"payloadJson\", status AS \"status\", TO_CHAR(created_at,'YYYY-MM-DD HH24:MI:SS') AS \"createdAt\" FROM tms_event_log ORDER BY id")
    List<Map<String, Object>> listEventLog();
    @Select("SELECT id AS \"id\", event_id AS \"eventId\", topic AS \"topic\", event_type AS \"eventType\", payload_json AS \"payloadJson\", status AS \"status\", TO_CHAR(created_at,'YYYY-MM-DD HH24:MI:SS') AS \"createdAt\" FROM tms_event_log WHERE id=#{id}")
    Map<String, Object> eventLogById(@Param("id") long id);
    @Insert("INSERT INTO tms_event_log (id, event_id, topic, event_type, payload_json, status, created_at) VALUES (#{m.id}, #{m.eventId}, #{m.topic}, #{m.eventType}, #{m.payloadJson}, #{m.status}, TO_TIMESTAMP(#{m.createdAt},'YYYY-MM-DD HH24:MI:SS'))")
    int insertEventLog(@Param("m") Map<String, Object> m);
    @Update("UPDATE tms_event_log SET event_id=#{m.eventId}, topic=#{m.topic}, event_type=#{m.eventType}, payload_json=#{m.payloadJson}, status=#{m.status}, created_at=TO_TIMESTAMP(#{m.createdAt},'YYYY-MM-DD HH24:MI:SS') WHERE id=#{m.id}")
    int updateEventLog(@Param("m") Map<String, Object> m);


    @Select("SELECT id AS \"id\", event_id AS \"eventId\", topic AS \"topic\", event_type AS \"eventType\", payload_json AS \"payloadJson\", error_message AS \"errorMessage\", status AS \"status\", retry_count AS \"retryCount\", TO_CHAR(created_at,'YYYY-MM-DD HH24:MI:SS') AS \"createdAt\", TO_CHAR(updated_at,'YYYY-MM-DD HH24:MI:SS') AS \"updatedAt\" FROM tms_exception_queue ORDER BY id")
    List<Map<String, Object>> listExceptionRow();
    @Select("SELECT id AS \"id\", event_id AS \"eventId\", topic AS \"topic\", event_type AS \"eventType\", payload_json AS \"payloadJson\", error_message AS \"errorMessage\", status AS \"status\", retry_count AS \"retryCount\", TO_CHAR(created_at,'YYYY-MM-DD HH24:MI:SS') AS \"createdAt\", TO_CHAR(updated_at,'YYYY-MM-DD HH24:MI:SS') AS \"updatedAt\" FROM tms_exception_queue WHERE id=#{id}")
    Map<String, Object> exceptionRowById(@Param("id") long id);
    @Insert("INSERT INTO tms_exception_queue (id, event_id, topic, event_type, payload_json, error_message, status, retry_count, created_at, updated_at) VALUES (#{m.id}, #{m.eventId}, #{m.topic}, #{m.eventType}, #{m.payloadJson}, #{m.errorMessage}, #{m.status}, #{m.retryCount}, TO_TIMESTAMP(#{m.createdAt},'YYYY-MM-DD HH24:MI:SS'), TO_TIMESTAMP(#{m.updatedAt},'YYYY-MM-DD HH24:MI:SS'))")
    int insertExceptionRow(@Param("m") Map<String, Object> m);
    @Update("UPDATE tms_exception_queue SET event_id=#{m.eventId}, topic=#{m.topic}, event_type=#{m.eventType}, payload_json=#{m.payloadJson}, error_message=#{m.errorMessage}, status=#{m.status}, retry_count=#{m.retryCount}, created_at=TO_TIMESTAMP(#{m.createdAt},'YYYY-MM-DD HH24:MI:SS'), updated_at=TO_TIMESTAMP(#{m.updatedAt},'YYYY-MM-DD HH24:MI:SS') WHERE id=#{m.id}")
    int updateExceptionRow(@Param("m") Map<String, Object> m);


    // ---- 专用查询 ----
    @Select("SELECT id AS \"id\", username AS \"username\", password_hash AS \"passwordHash\", name AS \"name\", role AS \"role\", driver_id AS \"driverId\", status AS \"status\" FROM tms_user WHERE username=#{username}")
    Map<String, Object> userByUsername(@Param("username") String username);
    @Select("SELECT COUNT(*) FROM tms_user WHERE role=#{role}")
    int countByRole(@Param("role") String role);
    @Select("SELECT id AS \"id\" FROM tms_store_point WHERE code=#{code}")
    Map<String, Object> storeIdByCode(@Param("code") String code);
    @Delete("DELETE FROM tms_plan_stop WHERE id=#{id}")
    int deletePlanStop(@Param("id") long id);
    @Delete("DELETE FROM tms_cost_allocation WHERE plan_id=#{planId}")
    int deleteCostAllocationByPlan(@Param("planId") long planId);
    @Select("SELECT id AS \"id\", event_id AS \"eventId\", topic AS \"topic\", event_type AS \"eventType\", aggregate_id AS \"aggregateId\", payload_json AS \"payloadJson\", status AS \"status\", attempts AS \"attempts\", TO_CHAR(created_at,'YYYY-MM-DD HH24:MI:SS') AS \"createdAt\", TO_CHAR(sent_at,'YYYY-MM-DD HH24:MI:SS') AS \"sentAt\" FROM tms_outbox WHERE status='PENDING' ORDER BY id")
    List<Map<String, Object>> pendingOutbox();
    @Select("SELECT id AS \"id\", event_id AS \"eventId\" FROM tms_outbox WHERE event_id=#{eventId}")
    Map<String, Object> outboxByEventId(@Param("eventId") String eventId);
    @Select("SELECT id AS \"id\", event_id AS \"eventId\", topic AS \"topic\", event_type AS \"eventType\", payload_json AS \"payloadJson\", status AS \"status\", TO_CHAR(created_at,'YYYY-MM-DD HH24:MI:SS') AS \"createdAt\" FROM tms_event_log WHERE event_id=#{eventId}")
    Map<String, Object> eventLogByEventId(@Param("eventId") String eventId);
    @Delete("DELETE FROM tms_event_log WHERE event_id=#{eventId}")
    int deleteEventLog(@Param("eventId") String eventId);
}
