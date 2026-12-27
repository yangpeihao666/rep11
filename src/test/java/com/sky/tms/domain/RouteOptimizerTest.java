package com.sky.tms.domain;

import org.junit.jupiter.api.Test;

import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

/** 路径优化：2-opt 不劣于最近邻基线、构造的交叉线路被改进、容量/时间窗评估。 */
class RouteOptimizerTest {

    private RouteOptimizer.Stop stop(String code, double lat, double lng) {
        return new RouteOptimizer.Stop(code, lat, lng, 7 * 60, 11 * 60, 20, 500, 2);
    }

    @Test
    void twoOptNotWorseThanNearestNeighborBaseline() {
        double depotLat = 35.72, depotLng = 139.72;
        List<RouteOptimizer.Stop> stops = Arrays.asList(
                stop("SH001", 35.73, 139.71), stop("SH002", 35.69, 139.70),
                stop("SH003", 35.76, 139.74), stop("SH004", 35.66, 139.76),
                stop("SH005", 35.79, 139.70), stop("SH006", 35.70, 139.78),
                stop("SH007", 35.64, 139.69), stop("SH008", 35.75, 139.66));
        double baseline = RouteOptimizer.routeDistanceKm(depotLat, depotLng,
                RouteOptimizer.nearestNeighbor(depotLat, depotLng, stops));
        double optimized = RouteOptimizer.routeDistanceKm(depotLat, depotLng,
                RouteOptimizer.optimize(depotLat, depotLng, stops));
        assertTrue(optimized <= baseline + 1e-9,
                "优化后 " + optimized + " 应不劣于最近邻基线 " + baseline);
        // 优化结果仍是全部门店的排列
        Set<String> codes = new HashSet<>();
        for (RouteOptimizer.Stop s : RouteOptimizer.optimize(depotLat, depotLng, stops)) {
            codes.add(s.storeCode);
        }
        assertEquals(8, codes.size());
    }

    @Test
    void twoOptFixesCrossingRoute() {
        // 正方形四角，交叉顺序（对角往返）应被 2-opt 改成绕圈，里程严格变短
        double depotLat = 35.70, depotLng = 139.70;
        List<RouteOptimizer.Stop> crossing = Arrays.asList(
                stop("A", 35.75, 139.75), stop("B", 35.65, 139.65),
                stop("C", 35.75, 139.65), stop("D", 35.65, 139.75));
        double before = RouteOptimizer.routeDistanceKm(depotLat, depotLng, crossing);
        double after = RouteOptimizer.routeDistanceKm(depotLat, depotLng,
                RouteOptimizer.twoOpt(depotLat, depotLng, crossing));
        assertTrue(after < before, "2-opt 应改进交叉线路：" + before + " -> " + after);
    }

    @Test
    void capacityCheck() {
        List<RouteOptimizer.Stop> stops = Arrays.asList(
                new RouteOptimizer.Stop("SH001", 35.73, 139.71, 420, 540, 20, 1500, 6),
                new RouteOptimizer.Stop("SH002", 35.69, 139.70, 450, 570, 25, 1200, 5));
        assertTrue(RouteOptimizer.capacityOk(stops, 3000, 12));
        assertFalse(RouteOptimizer.capacityOk(stops, 2000, 12)); // 载重超
        assertFalse(RouteOptimizer.capacityOk(stops, 3000, 10)); // 容积超
    }

    @Test
    void timeWindowEvaluationLateAndWait() {
        // 远店时间窗很早 -> 晚到标记；早到等待计入 ETA（ETA 不早于窗开）
        RouteOptimizer.Stop far = new RouteOptimizer.Stop("SH001", 36.20, 140.20,
                7 * 60, 7 * 60 + 30, 20, 500, 2);
        RouteOptimizer.Evaluation late = RouteOptimizer.evaluate(35.72, 139.72,
                Collections.singletonList(far), 6 * 60, 35);
        assertEquals(1, late.lateCount);
        assertFalse(late.feasible(600));

        RouteOptimizer.Stop near = new RouteOptimizer.Stop("SH001", 35.73, 139.71,
                9 * 60, 10 * 60, 20, 500, 2);
        RouteOptimizer.Evaluation wait = RouteOptimizer.evaluate(35.72, 139.72,
                Collections.singletonList(near), 6 * 60, 35);
        assertEquals(0, wait.lateCount);
        assertEquals(9 * 60, (int) wait.etaMinutes.get(0)); // 早到等到 09:00
        assertTrue(wait.feasible(600));
        assertFalse(wait.feasible(60)); // 工时超上限不可行
    }
}
