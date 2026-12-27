package com.sky.tms.domain;

import com.sky.tms.common.BizException;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** 配载逆序/超载/温区分区、成本计算与分摊合计、状态机白名单、温区报警。 */
class LoadingCostStateTest {

    @Test
    void loadingOrderIsReverseOfDelivery() {
        List<LoadingPlanner.Item> items = Arrays.asList(
                new LoadingPlanner.Item("SH001", 1, 800, 3.2, "AMBIENT,CHILLED"),
                new LoadingPlanner.Item("SH002", 2, 1200, 4.8, "AMBIENT,CHILLED,FROZEN"),
                new LoadingPlanner.Item("SH003", 3, 650, 2.6, "AMBIENT,CHILLED"));
        LoadingPlanner.Result r = LoadingPlanner.plan(items, 3000, 12, "AMBIENT,CHILLED,FROZEN");
        assertTrue(r.ok());
        assertEquals("SH003", r.loadOrder.get(0).storeCode); // 后送先装
        assertEquals("SH001", r.loadOrder.get(2).storeCode); // 先送后装（靠车门）
        assertEquals(2650.0, r.totalWeightKg, 0.001);
    }

    @Test
    void loadingOverloadAndZoneMismatch() {
        List<LoadingPlanner.Item> items = Arrays.asList(
                new LoadingPlanner.Item("SH004", 1, 1500, 6.0, "AMBIENT,CHILLED,FROZEN"),
                new LoadingPlanner.Item("SH002", 2, 1200, 4.8, "AMBIENT,CHILLED,FROZEN"));
        // 常温车装冷冻货：温区不匹配 + 载重超 1500
        LoadingPlanner.Result r = LoadingPlanner.plan(items, 1500, 7, "AMBIENT");
        assertTrue(r.overloaded);
        assertEquals(2, r.zoneMismatchStores.size());
        assertFalse(r.ok());
    }

    @Test
    void costCalculation() {
        CostCalculator.Cost c = CostCalculator.calculate(new BigDecimal("100"), 180,
                new BigDecimal("18"), new BigDecimal("7.5"),
                new BigDecimal("0.6"), new BigDecimal("45"));
        assertEquals(new BigDecimal("18.00"), c.fuelLiters);
        assertEquals(new BigDecimal("135.00"), c.fuelCost);
        assertEquals(new BigDecimal("60.00"), c.tollCost);
        assertEquals(new BigDecimal("3.00"), c.driverHours);
        assertEquals(new BigDecimal("135.00"), c.driverCost);
        assertEquals(new BigDecimal("330.00"), c.totalCost);
    }

    @Test
    void allocationSumsExactlyToTotal() {
        List<BigDecimal> amounts = CostCalculator.allocate(new BigDecimal("100.00"),
                Arrays.asList(new BigDecimal("800"), new BigDecimal("650"), new BigDecimal("333")));
        BigDecimal sum = amounts.stream().reduce(BigDecimal.ZERO, BigDecimal::add);
        assertEquals(new BigDecimal("100.00"), sum);
        // 全零权重均摊且合计相等
        List<BigDecimal> even = CostCalculator.allocate(new BigDecimal("10.00"),
                Arrays.asList(BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO));
        assertEquals(new BigDecimal("10.00"),
                even.stream().reduce(BigDecimal.ZERO, BigDecimal::add));
    }

    @Test
    void stateMachineWhitelist() {
        assertTrue(StateMachine.canPlan("DRAFT", "PUBLISHED"));
        assertTrue(StateMachine.canPlan("LOADED", "DEPARTED"));
        assertFalse(StateMachine.canPlan("DRAFT", "DEPARTED")); // 未发布未装车不能发车
        assertFalse(StateMachine.canPlan("COST_CLOSED", "DRAFT"));
        assertThrows(BizException.class, () -> StateMachine.requirePlan("DRAFT", "DEPARTED"));
        assertTrue(StateMachine.canTask("ARRIVED", "SIGNED"));
        assertFalse(StateMachine.canTask("PENDING", "SIGNED")); // 未到店不能签收
        assertTrue(StateMachine.canOrder("PLANNED", "IN_TRANSIT"));
        assertFalse(StateMachine.canOrder("SIGNED", "IN_TRANSIT"));
    }

    @Test
    void tempZoneAlarmThresholds() {
        assertFalse(TempZone.isAlarm("CHILLED", new BigDecimal("3.4")));
        assertTrue(TempZone.isAlarm("CHILLED", new BigDecimal("6.2"))); // 冷藏超 5℃
        assertFalse(TempZone.isAlarm("FROZEN", new BigDecimal("-20")));
        assertTrue(TempZone.isAlarm("FROZEN", new BigDecimal("-10"))); // 冷冻高于 -18℃
        assertTrue(TempZone.coveredBy("AMBIENT,CHILLED", "AMBIENT,CHILLED,FROZEN"));
        assertFalse(TempZone.coveredBy("FROZEN", "AMBIENT,CHILLED"));
    }
}
