package com.sky.tms;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * 餐饮集团物流配送 TMS 启动类（端口 8086）。
 * 定位：配送域——主数据/配送计划路径优化/装车发车/在途签收冷链/成本绩效；
 * 不管库存账本（ERP，发货事件入站生成配送单）、订货需求（订货系统，requisition-events 入站）、
 * 钱（财务，成本关闭只发 DELIVERY_COST_CLOSED 事件）、统一登录（门户 Keycloak，OIDC 默认关）。
 * 单模块分包同 HR/MES：controller/service/mapper/domain/config/integration。
 * demo profile 时 MyBatis 不装配，TmsMapper 由内存仓储实现（见 InMemoryTmsMapper）。
 */
@SpringBootApplication
@EnableScheduling // Outbox 发布器需要定时任务
public class SkyTmsApplication {
    public static void main(String[] args) {
        SpringApplication.run(SkyTmsApplication.class, args);
    }
}
