package com.sky.tms.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;

/** 物流配送系统自定义配置（application.yml 的 sky.tms.*），密钥只从环境变量注入。 */
@Data
@Component
@ConfigurationProperties(prefix = "sky.tms")
public class TmsProperties {
    private Jwt jwt = new Jwt();
    private Oidc oidc = new Oidc();
    private Kafka kafka = new Kafka();
    private Route route = new Route();
    private Cost cost = new Cost();
    private AdminBootstrap adminBootstrap = new AdminBootstrap();

    @Data public static class Jwt {
        private String secret;
        private long ttlMillis = 7200000L;
    }
    @Data public static class Oidc {
        /** 默认关：关时只认本地 JWT；开启后与本地账密并行。 */
        private boolean enabled = false;
        /** Keycloak issuer，例 http://localhost:8180/auth/realms/sky-group；开启时必填。 */
        private String issuerUri;
        private String jwksUri;
        private String clientId = "tms";
        /** 期望 aud；为空不校验，配 audience mapper 后再收紧。 */
        private String audience;
    }
    @Data public static class Kafka {
        /** 默认关：关时不装配消费者，Outbox 只落库不发送。 */
        private boolean enabled = false;
        /** 出站：delivery-events（DELIVERY_DEPARTED/ARRIVED/SIGNED/EXCEPTION/COST_CLOSED）。 */
        private String deliveryTopic = "delivery-events";
        /** 入站：inventory-events（ERP 发货 -> 生成配送单）。 */
        private String inventoryTopic = "inventory-events";
        /** 入站：requisition-events（订货批准预排/取消联动）。 */
        private String requisitionTopic = "requisition-events";
        /** 入站：wms-events（WMS 集货完成 COLLECTION_COMPLETED -> 待装车）。 */
        private String wmsTopic = "wms-events";
    }
    @Data public static class Route {
        /** 平均车速 km/h（ETA/时间窗可行性估算）。 */
        private double avgSpeedKmh = 35;
        /** 计划发车时刻 HH:mm。 */
        private String departTime = "06:00";
        /** 司机单趟工时上限（分钟），生成计划时校验。 */
        private int maxDriverMinutes = 600;
    }
    @Data public static class Cost {
        /** 油耗 L/100km。 */
        private BigDecimal fuelLitersPer100km = new BigDecimal("18");
        /** 油价 元/L。 */
        private BigDecimal fuelPricePerLiter = new BigDecimal("7.5");
        /** 高速费 元/km（演示按里程折算）。 */
        private BigDecimal tollPerKm = new BigDecimal("0.6");
        /** 司机工时 元/h。 */
        private BigDecimal driverWagePerHour = new BigDecimal("45");
    }
    @Data public static class AdminBootstrap {
        private String username;
        private String password;
    }
}
