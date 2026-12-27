-- =====================================================================
-- 餐饮集团物流配送 TMS 建库脚本（Oracle 19c+/21c，兼容 XE/Free）
-- 定位：配送域（主数据/配送计划/装车发车/在途签收冷链/成本绩效）；
-- ERP 发货（inventory-events）与订货需求（requisition-events）入站生成配送单，
-- 配送事件（delivery-events）经 Outbox 出站，成本关闭发 DELIVERY_COST_CLOSED 给财务。
-- 用法：以应用用户连接后整脚本执行。id 统一取 seq_tms_id（种子占用 1..999）。
-- 演示账号见种子段注释，上线前必须改密或删除。
-- =====================================================================
CREATE SEQUENCE seq_tms_id START WITH 1000 INCREMENT BY 1 NOCACHE;

CREATE TABLE tms_user (
    id NUMBER(19) NOT NULL,
    username VARCHAR2(128),
    password_hash VARCHAR2(255),
    name VARCHAR2(128),
    role VARCHAR2(128),
    driver_id NUMBER(19),
    status NUMBER(18,4),
    CONSTRAINT pk_tms_user PRIMARY KEY (id),
    CONSTRAINT uk_tms_user UNIQUE (username)
);
COMMENT ON TABLE tms_user IS '系统用户 role=ADMIN/DISPATCHER/DRIVER/READONLY driver_id为司机范围隔离锚点';
CREATE TABLE tms_center (
    id NUMBER(19) NOT NULL,
    code VARCHAR2(128),
    name VARCHAR2(128),
    address VARCHAR2(512),
    lat NUMBER(18,4),
    lng NUMBER(18,4),
    status NUMBER(18,4),
    CONSTRAINT pk_tms_center PRIMARY KEY (id),
    CONSTRAINT uk_tms_center UNIQUE (code)
);
COMMENT ON TABLE tms_center IS '配送中心 lat/lng为路径优化起点坐标';
CREATE TABLE tms_store_point (
    id NUMBER(19) NOT NULL,
    code VARCHAR2(128),
    name VARCHAR2(128),
    address VARCHAR2(512),
    lat NUMBER(18,4),
    lng NUMBER(18,4),
    window_start VARCHAR2(128),
    window_end VARCHAR2(128),
    unload_minutes NUMBER(18,4),
    zones VARCHAR2(1024),
    status NUMBER(18,4),
    CONSTRAINT pk_tms_store_point PRIMARY KEY (id),
    CONSTRAINT uk_tms_store_point UNIQUE (code)
);
COMMENT ON TABLE tms_store_point IS '门店配送点 window_start/end收货时间窗HH:mm zones温区需求逗号分隔AMBIENT/CHILLED/FROZEN';
CREATE TABLE tms_vehicle (
    id NUMBER(19) NOT NULL,
    plate_no VARCHAR2(128),
    vehicle_type VARCHAR2(128),
    capacity_kg NUMBER(18,4),
    capacity_volume NUMBER(18,4),
    zones VARCHAR2(1024),
    inspection_expiry DATE,
    insurance_expiry DATE,
    status VARCHAR2(128),
    CONSTRAINT pk_tms_vehicle PRIMARY KEY (id),
    CONSTRAINT uk_tms_vehicle UNIQUE (plate_no)
);
COMMENT ON TABLE tms_vehicle IS '车辆 capacity_kg载重 capacity_volume容积m3 zones温区舱能力 status=AVAILABLE/IN_USE/MAINTENANCE';
CREATE TABLE tms_driver (
    id NUMBER(19) NOT NULL,
    code VARCHAR2(128),
    name VARCHAR2(128),
    license_level VARCHAR2(128),
    license_expiry DATE,
    fleet VARCHAR2(128),
    phone VARCHAR2(128),
    status VARCHAR2(128),
    CONSTRAINT pk_tms_driver PRIMARY KEY (id),
    CONSTRAINT uk_tms_driver UNIQUE (code)
);
COMMENT ON TABLE tms_driver IS '司机 license_level驾照等级 status=AVAILABLE/OFF';
CREATE TABLE tms_route_template (
    id NUMBER(19) NOT NULL,
    code VARCHAR2(128),
    name VARCHAR2(128),
    center_code VARCHAR2(128),
    store_codes VARCHAR2(1024),
    vehicle_type VARCHAR2(128),
    depart_time VARCHAR2(128),
    status NUMBER(18,4),
    CONSTRAINT pk_tms_route_template PRIMARY KEY (id),
    CONSTRAINT uk_tms_route_template UNIQUE (code)
);
COMMENT ON TABLE tms_route_template IS '线路模板 store_codes门店顺序逗号分隔';
CREATE TABLE tms_delivery_order (
    id NUMBER(19) NOT NULL,
    order_no VARCHAR2(128),
    delivery_date DATE,
    store_code VARCHAR2(128),
    center_code VARCHAR2(128),
    source VARCHAR2(128),
    source_ref VARCHAR2(128),
    requisition_number VARCHAR2(128), -- 关联订货单号（建单时保存，签收回带/取消联动）
    total_qty NUMBER(18,4),
    total_weight_kg NUMBER(18,4),
    total_volume NUMBER(18,4),
    zones VARCHAR2(1024),
    status VARCHAR2(128),
    created_at TIMESTAMP,
    CONSTRAINT pk_tms_delivery_order PRIMARY KEY (id),
    CONSTRAINT uk_tms_delivery_order UNIQUE (order_no)
);
COMMENT ON TABLE tms_delivery_order IS '配送单 source=MANUAL/ERP_INVENTORY/REQUISITION/WMS_COLLECTION status=PENDING预排/READY_TO_LOAD待装车/PLANNED/IN_TRANSIT/SIGNED/PARTIAL/REJECTED/EXCEPTION/CANCELLED';
-- 存量库迁移：ALTER TABLE tms_delivery_order ADD requisition_number VARCHAR2(128);
CREATE TABLE tms_plan (
    id NUMBER(19) NOT NULL,
    plan_no VARCHAR2(128),
    delivery_date DATE,
    center_code VARCHAR2(128),
    vehicle_id NUMBER(19),
    driver_id NUMBER(19),
    status VARCHAR2(128),
    total_distance_km NUMBER(18,4),
    total_weight_kg NUMBER(18,4),
    total_volume NUMBER(18,4),
    load_rate NUMBER(18,4),
    depart_time VARCHAR2(128),
    seal_no VARCHAR2(128),
    departed_at TIMESTAMP,
    completed_at TIMESTAMP,
    created_at TIMESTAMP,
    CONSTRAINT pk_tms_plan PRIMARY KEY (id),
    CONSTRAINT uk_tms_plan UNIQUE (plan_no)
);
COMMENT ON TABLE tms_plan IS '配送计划（一车一趟） status=DRAFT/PUBLISHED/LOADING/LOADED/DEPARTED/COMPLETED/COST_CLOSED/CANCELLED';
CREATE TABLE tms_plan_stop (
    id NUMBER(19) NOT NULL,
    plan_id NUMBER(19),
    order_id NUMBER(19),
    store_code VARCHAR2(128),
    seq NUMBER(18,4),
    eta VARCHAR2(128),
    distance_from_prev_km NUMBER(18,4),
    status VARCHAR2(128),
    arrived_at TIMESTAMP,
    signed_at TIMESTAMP,
    received_qty NUMBER(18,4),
    damaged_qty NUMBER(18,4),
    rejected_qty NUMBER(18,4),
    signer VARCHAR2(128),
    exception_type VARCHAR2(128),
    exception_note VARCHAR2(1024),
    CONSTRAINT pk_tms_plan_stop PRIMARY KEY (id)
);
COMMENT ON TABLE tms_plan_stop IS '计划停靠点=司机任务 status=PENDING/ARRIVED/SIGNED/PARTIAL/REJECTED/EXCEPTION';
CREATE TABLE tms_temperature_log (
    id NUMBER(19) NOT NULL,
    plan_id NUMBER(19),
    task_id NUMBER(19),
    zone VARCHAR2(128),
    temp NUMBER(18,4),
    threshold_min NUMBER(18,4),
    threshold_max NUMBER(18,4),
    alarm NUMBER(18,4),
    recorded_at TIMESTAMP,
    recorded_by VARCHAR2(128),
    CONSTRAINT pk_tms_temperature_log PRIMARY KEY (id)
);
COMMENT ON TABLE tms_temperature_log IS '冷链温度上报 alarm=1超温报警';
CREATE TABLE tms_delivery_cost (
    id NUMBER(19) NOT NULL,
    plan_id NUMBER(19),
    distance_km NUMBER(18,4),
    fuel_liters NUMBER(18,4),
    fuel_cost NUMBER(18,4),
    toll_cost NUMBER(18,4),
    driver_hours NUMBER(18,4),
    driver_cost NUMBER(18,4),
    total_cost NUMBER(18,4),
    status VARCHAR2(128),
    closed_at TIMESTAMP,
    CONSTRAINT pk_tms_delivery_cost PRIMARY KEY (id)
);
COMMENT ON TABLE tms_delivery_cost IS '单趟成本 status=OPEN/CLOSED';
CREATE TABLE tms_cost_allocation (
    id NUMBER(19) NOT NULL,
    cost_id NUMBER(19),
    plan_id NUMBER(19),
    store_code VARCHAR2(128),
    weight_kg NUMBER(18,4),
    ratio NUMBER(18,4),
    amount NUMBER(18,4),
    CONSTRAINT pk_tms_cost_allocation PRIMARY KEY (id)
);
COMMENT ON TABLE tms_cost_allocation IS '成本按门店载重占比分摊 合计=单趟总成本';
CREATE TABLE tms_outbox (
    id NUMBER(19) NOT NULL,
    event_id NUMBER(19),
    topic VARCHAR2(128),
    event_type VARCHAR2(128),
    aggregate_id NUMBER(19),
    payload_json CLOB,
    status VARCHAR2(128),
    attempts NUMBER(18,4),
    created_at TIMESTAMP,
    sent_at TIMESTAMP,
    CONSTRAINT pk_tms_outbox PRIMARY KEY (id),
    CONSTRAINT uk_tms_outbox UNIQUE (event_id)
);
COMMENT ON TABLE tms_outbox IS '出站事件Outbox delivery-events Kafka关时只落库';
CREATE TABLE tms_event_log (
    id NUMBER(19) NOT NULL,
    event_id NUMBER(19),
    topic VARCHAR2(128),
    event_type VARCHAR2(128),
    payload_json CLOB,
    status VARCHAR2(128),
    created_at TIMESTAMP,
    CONSTRAINT pk_tms_event_log PRIMARY KEY (id),
    CONSTRAINT uk_tms_event_log UNIQUE (event_id)
);
COMMENT ON TABLE tms_event_log IS '入站事件幂等日志 event_id唯一';
CREATE TABLE tms_exception_queue (
    id NUMBER(19) NOT NULL,
    event_id NUMBER(19),
    topic VARCHAR2(128),
    event_type VARCHAR2(128),
    payload_json CLOB,
    error_message VARCHAR2(1024),
    status VARCHAR2(128),
    retry_count NUMBER(18,4),
    created_at TIMESTAMP,
    updated_at TIMESTAMP,
    CONSTRAINT pk_tms_exception_queue PRIMARY KEY (id)
);
COMMENT ON TABLE tms_exception_queue IS '入站异常队列 status=OPEN/RESOLVED 可重试';
-- =====================================================================
-- 种子数据（与 demo profile 内存种子同口径，日期相对 SYSDATE）
-- 演示账号（上线必改/删除，并用 TMS_ADMIN_USERNAME/PASSWORD 初始化正式管理员）：
--   admin/Admin@123456 管理员、dispatcher/Dispatch@123456 调度、
--   driver1/Driver@123456 司机（D001）、driver2/Driver@123456 司机（D002）、
--   readonly/Read@123456 只读。口令为 PBKDF2 哈希（固定盐，仅演示）。
-- =====================================================================
INSERT INTO tms_user (id, username, password_hash, name, role, driver_id, status) VALUES (1, 'admin', '120000:c2t5dG1zLWRlbW8tc2FsdA==:Xn/kddh/2NoNmVFct8cxbdQHpRsVKuL6vf0EYxMIHss=', '系统管理员', 'ADMIN', NULL, 1);
INSERT INTO tms_user (id, username, password_hash, name, role, driver_id, status) VALUES (2, 'dispatcher', '120000:c2t5dG1zLWRlbW8tc2FsdA==:C7/h+RzbqYrGXpIAXElbz29Ikrcpy/Hocy2Ty7kfRBw=', '调度员小林', 'DISPATCHER', NULL, 1);
INSERT INTO tms_user (id, username, password_hash, name, role, driver_id, status) VALUES (3, 'driver1', '120000:c2t5dG1zLWRlbW8tc2FsdA==:SwNwsdxwg1HQsKc1HNMZLaEFSXT/0ZEqv9Cp4l6DXJo=', '司机田中', 'DRIVER', 11, 1);
INSERT INTO tms_user (id, username, password_hash, name, role, driver_id, status) VALUES (4, 'driver2', '120000:c2t5dG1zLWRlbW8tc2FsdA==:SwNwsdxwg1HQsKc1HNMZLaEFSXT/0ZEqv9Cp4l6DXJo=', '司机佐藤', 'DRIVER', 12, 1);
INSERT INTO tms_user (id, username, password_hash, name, role, driver_id, status) VALUES (5, 'readonly', '120000:c2t5dG1zLWRlbW8tc2FsdA==:jFFOxRBqUvyNP4PLPNqrVOz1djVgihFI/B0p2Ch2aHo=', '只读访客', 'READONLY', NULL, 1);

INSERT INTO tms_center (id, code, name, address, lat, lng, status) VALUES (31, 'DC001', '东京北配送中心', '东京都北区赤羽台', 35.7200, 139.7200, 1);
INSERT INTO tms_store_point (id, code, name, address, lat, lng, window_start, window_end, unload_minutes, zones, status) VALUES (41, 'SH001', '赤羽店', '东京都（演示）', 35.7300, 139.7100, '07:00', '09:00', 20, 'AMBIENT,CHILLED', 1);
INSERT INTO tms_store_point (id, code, name, address, lat, lng, window_start, window_end, unload_minutes, zones, status) VALUES (42, 'SH002', '池袋店', '东京都（演示）', 35.6900, 139.7000, '07:30', '09:30', 25, 'AMBIENT,CHILLED,FROZEN', 1);
INSERT INTO tms_store_point (id, code, name, address, lat, lng, window_start, window_end, unload_minutes, zones, status) VALUES (43, 'SH003', '王子店', '东京都（演示）', 35.7600, 139.7400, '08:00', '10:00', 20, 'AMBIENT,CHILLED', 1);
INSERT INTO tms_store_point (id, code, name, address, lat, lng, window_start, window_end, unload_minutes, zones, status) VALUES (44, 'SH004', '上野店', '东京都（演示）', 35.6600, 139.7600, '08:00', '10:30', 30, 'AMBIENT,CHILLED,FROZEN', 1);
INSERT INTO tms_store_point (id, code, name, address, lat, lng, window_start, window_end, unload_minutes, zones, status) VALUES (45, 'SH005', '板桥店', '东京都（演示）', 35.7900, 139.7000, '07:00', '08:30', 15, 'AMBIENT', 1);
INSERT INTO tms_store_point (id, code, name, address, lat, lng, window_start, window_end, unload_minutes, zones, status) VALUES (46, 'SH006', '浅草店', '东京都（演示）', 35.7000, 139.7800, '09:00', '11:00', 25, 'CHILLED,FROZEN', 1);
INSERT INTO tms_store_point (id, code, name, address, lat, lng, window_start, window_end, unload_minutes, zones, status) VALUES (47, 'SH007', '新宿店', '东京都（演示）', 35.6400, 139.6900, '09:30', '11:30', 20, 'AMBIENT,CHILLED', 1);
INSERT INTO tms_store_point (id, code, name, address, lat, lng, window_start, window_end, unload_minutes, zones, status) VALUES (48, 'SH008', '练马店', '东京都（演示）', 35.7500, 139.6600, '08:30', '10:30', 20, 'AMBIENT,FROZEN', 1);

INSERT INTO tms_vehicle (id, plate_no, vehicle_type, capacity_kg, capacity_volume, zones, inspection_expiry, insurance_expiry, status) VALUES (21, '品川800あ1001', '冷冻冷藏车', 3000, 12, 'AMBIENT,CHILLED,FROZEN', TRUNC(SYSDATE)+180, TRUNC(SYSDATE)+200, 'AVAILABLE');
INSERT INTO tms_vehicle (id, plate_no, vehicle_type, capacity_kg, capacity_volume, zones, inspection_expiry, insurance_expiry, status) VALUES (22, '品川800あ1002', '冷藏车', 2000, 9, 'AMBIENT,CHILLED', TRUNC(SYSDATE)+150, TRUNC(SYSDATE)+170, 'AVAILABLE');
INSERT INTO tms_vehicle (id, plate_no, vehicle_type, capacity_kg, capacity_volume, zones, inspection_expiry, insurance_expiry, status) VALUES (23, '品川800あ1003', '冷冻冷藏车', 2500, 10, 'AMBIENT,CHILLED,FROZEN', TRUNC(SYSDATE)+210, TRUNC(SYSDATE)+190, 'AVAILABLE');
INSERT INTO tms_vehicle (id, plate_no, vehicle_type, capacity_kg, capacity_volume, zones, inspection_expiry, insurance_expiry, status) VALUES (24, '品川800あ1004', '常温厢式车', 1500, 7, 'AMBIENT', TRUNC(SYSDATE)+12, TRUNC(SYSDATE)+160, 'AVAILABLE');

INSERT INTO tms_driver (id, code, name, license_level, license_expiry, fleet, phone, status) VALUES (11, 'D001', '田中健', '中型', TRUNC(SYSDATE)+400, '自有车队', '090-0000-0001', 'AVAILABLE');
INSERT INTO tms_driver (id, code, name, license_level, license_expiry, fleet, phone, status) VALUES (12, 'D002', '佐藤亮', '中型', TRUNC(SYSDATE)+500, '自有车队', '090-0000-0002', 'AVAILABLE');
INSERT INTO tms_driver (id, code, name, license_level, license_expiry, fleet, phone, status) VALUES (13, 'D003', '铃木翔', '准中型', TRUNC(SYSDATE)+300, '自有车队', '090-0000-0003', 'AVAILABLE');
INSERT INTO tms_driver (id, code, name, license_level, license_expiry, fleet, phone, status) VALUES (14, 'D004', '高桥诚', '中型', TRUNC(SYSDATE)+600, '合作车队', '090-0000-0004', 'AVAILABLE');
INSERT INTO tms_driver (id, code, name, license_level, license_expiry, fleet, phone, status) VALUES (15, 'D005', '渡边学', '准中型', TRUNC(SYSDATE)+20, '合作车队', '090-0000-0005', 'AVAILABLE');

INSERT INTO tms_route_template (id, code, name, center_code, store_codes, vehicle_type, depart_time, status) VALUES (51, 'RT-NORTH', '北线模板', 'DC001', 'SH005,SH001,SH008,SH003', '冷冻冷藏车', '06:00', 1);
INSERT INTO tms_route_template (id, code, name, center_code, store_codes, vehicle_type, depart_time, status) VALUES (52, 'RT-SOUTH', '南线模板', 'DC001', 'SH002,SH007,SH004,SH006', '冷冻冷藏车', '06:30', 1);

-- 昨日已完成计划：签收/温度样本/成本关闭，报表有数可看
INSERT INTO tms_delivery_order (id, order_no, delivery_date, store_code, center_code, source, source_ref, total_qty, total_weight_kg, total_volume, zones, status, created_at) VALUES (61, 'DO-SEED-Y-001', TRUNC(SYSDATE)-1, 'SH001', 'DC001', 'ERP_INVENTORY', 'SHIP-Y-001', 120, 800, 3.2, 'AMBIENT,CHILLED', 'SIGNED', SYSTIMESTAMP);
INSERT INTO tms_delivery_order (id, order_no, delivery_date, store_code, center_code, source, source_ref, total_qty, total_weight_kg, total_volume, zones, status, created_at) VALUES (62, 'DO-SEED-Y-002', TRUNC(SYSDATE)-1, 'SH003', 'DC001', 'REQUISITION', 'REQ-Y-002', 90, 650, 2.6, 'AMBIENT,CHILLED', 'PARTIAL', SYSTIMESTAMP);
INSERT INTO tms_plan (id, plan_no, delivery_date, center_code, vehicle_id, driver_id, status, total_distance_km, total_weight_kg, total_volume, load_rate, depart_time, seal_no, departed_at, completed_at, created_at) VALUES (71, 'PLN-SEED-Y-001', TRUNC(SYSDATE)-1, 'DC001', 21, 11, 'COST_CLOSED', 18.40, 1450, 5.8, 0.48, '06:00', 'SEAL-Y-001', TRUNC(SYSDATE)-1+6/24+5/1440, TRUNC(SYSDATE)-1+8/24+40/1440, TRUNC(SYSDATE)-1+5/24+30/1440);
INSERT INTO tms_plan_stop (id, plan_id, order_id, store_code, seq, eta, distance_from_prev_km, status, arrived_at, signed_at, received_qty, damaged_qty, rejected_qty, signer, exception_type, exception_note) VALUES (81, 71, 61, 'SH001', 1, '07:10', 3.10, 'SIGNED', TRUNC(SYSDATE)-1+7/24+8/1440, TRUNC(SYSDATE)-1+7/24+28/1440, 120, 0, 0, '店长山田', NULL, NULL);
INSERT INTO tms_plan_stop (id, plan_id, order_id, store_code, seq, eta, distance_from_prev_km, status, arrived_at, signed_at, received_qty, damaged_qty, rejected_qty, signer, exception_type, exception_note) VALUES (82, 71, 62, 'SH003', 2, '08:05', 6.20, 'PARTIAL', TRUNC(SYSDATE)-1+8/24+2/1440, TRUNC(SYSDATE)-1+8/24+22/1440, 87, 2, 1, '副店长中村', NULL, NULL);
INSERT INTO tms_temperature_log (id, plan_id, task_id, zone, temp, threshold_min, threshold_max, alarm, recorded_at, recorded_by) VALUES (101, 71, 81, 'CHILLED', 3.4, 0, 5, 0, TRUNC(SYSDATE)-1+6/24+30/1440, 'driver1');
INSERT INTO tms_temperature_log (id, plan_id, task_id, zone, temp, threshold_min, threshold_max, alarm, recorded_at, recorded_by) VALUES (102, 71, 81, 'CHILLED', 6.2, 0, 5, 1, TRUNC(SYSDATE)-1+7/24, 'driver1');
INSERT INTO tms_temperature_log (id, plan_id, task_id, zone, temp, threshold_min, threshold_max, alarm, recorded_at, recorded_by) VALUES (103, 71, 82, 'AMBIENT', 18.5, 5, 30, 0, TRUNC(SYSDATE)-1+8/24, 'driver1');
INSERT INTO tms_delivery_cost (id, plan_id, distance_km, fuel_liters, fuel_cost, toll_cost, driver_hours, driver_cost, total_cost, status, closed_at) VALUES (91, 71, 18.40, 3.31, 24.83, 11.04, 2.58, 116.10, 151.97, 'CLOSED', TRUNC(SYSDATE)-1+9/24);
INSERT INTO tms_cost_allocation (id, cost_id, plan_id, store_code, weight_kg, ratio, amount) VALUES (92, 91, 71, 'SH001', 800, 0.5517, 83.85);
INSERT INTO tms_cost_allocation (id, cost_id, plan_id, store_code, weight_kg, ratio, amount) VALUES (93, 91, 71, 'SH003', 650, 0.4483, 68.12);

-- 当日待排配送单（8 门店各一单，生成计划演示入口）
INSERT INTO tms_delivery_order (id, order_no, delivery_date, store_code, center_code, source, source_ref, total_qty, total_weight_kg, total_volume, zones, status, created_at) VALUES (111, 'DO-SEED-T-001', TRUNC(SYSDATE), 'SH001', 'DC001', 'ERP_INVENTORY', 'SHIP-T-001', 120, 800, 3.2, 'AMBIENT,CHILLED', 'PENDING', SYSTIMESTAMP);
INSERT INTO tms_delivery_order (id, order_no, delivery_date, store_code, center_code, source, source_ref, total_qty, total_weight_kg, total_volume, zones, status, created_at) VALUES (112, 'DO-SEED-T-002', TRUNC(SYSDATE), 'SH002', 'DC001', 'ERP_INVENTORY', 'SHIP-T-002', 180, 1200, 4.8, 'AMBIENT,CHILLED,FROZEN', 'PENDING', SYSTIMESTAMP);
INSERT INTO tms_delivery_order (id, order_no, delivery_date, store_code, center_code, source, source_ref, total_qty, total_weight_kg, total_volume, zones, status, created_at) VALUES (113, 'DO-SEED-T-003', TRUNC(SYSDATE), 'SH003', 'DC001', 'REQUISITION', 'REQ-T-003', 90, 650, 2.6, 'AMBIENT,CHILLED', 'PENDING', SYSTIMESTAMP);
INSERT INTO tms_delivery_order (id, order_no, delivery_date, store_code, center_code, source, source_ref, total_qty, total_weight_kg, total_volume, zones, status, created_at) VALUES (114, 'DO-SEED-T-004', TRUNC(SYSDATE), 'SH004', 'DC001', 'ERP_INVENTORY', 'SHIP-T-004', 220, 1500, 6.0, 'AMBIENT,CHILLED,FROZEN', 'PENDING', SYSTIMESTAMP);
INSERT INTO tms_delivery_order (id, order_no, delivery_date, store_code, center_code, source, source_ref, total_qty, total_weight_kg, total_volume, zones, status, created_at) VALUES (115, 'DO-SEED-T-005', TRUNC(SYSDATE), 'SH005', 'DC001', 'REQUISITION', 'REQ-T-005', 60, 400, 1.6, 'AMBIENT', 'PENDING', SYSTIMESTAMP);
INSERT INTO tms_delivery_order (id, order_no, delivery_date, store_code, center_code, source, source_ref, total_qty, total_weight_kg, total_volume, zones, status, created_at) VALUES (116, 'DO-SEED-T-006', TRUNC(SYSDATE), 'SH006', 'DC001', 'ERP_INVENTORY', 'SHIP-T-006', 130, 900, 3.6, 'CHILLED,FROZEN', 'PENDING', SYSTIMESTAMP);
INSERT INTO tms_delivery_order (id, order_no, delivery_date, store_code, center_code, source, source_ref, total_qty, total_weight_kg, total_volume, zones, status, created_at) VALUES (117, 'DO-SEED-T-007', TRUNC(SYSDATE), 'SH007', 'DC001', 'REQUISITION', 'REQ-T-007', 100, 700, 2.8, 'AMBIENT,CHILLED', 'PENDING', SYSTIMESTAMP);
INSERT INTO tms_delivery_order (id, order_no, delivery_date, store_code, center_code, source, source_ref, total_qty, total_weight_kg, total_volume, zones, status, created_at) VALUES (118, 'DO-SEED-T-008', TRUNC(SYSDATE), 'SH008', 'DC001', 'ERP_INVENTORY', 'SHIP-T-008', 110, 850, 3.4, 'AMBIENT,FROZEN', 'PENDING', SYSTIMESTAMP);

COMMIT;
