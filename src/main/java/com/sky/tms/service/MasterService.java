package com.sky.tms.service;

import com.sky.tms.mapper.TmsMapper;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;

/**
 * 主数据查询：配送中心 / 门店配送点 / 车辆 / 司机 / 线路模板。
 * 列表直接返回数组（演示规模不分页，见 docs/backend-notes.md）。
 */
@Service
public class MasterService {
    private final TmsMapper mapper;
    public MasterService(TmsMapper mapper) { this.mapper = mapper; }

    public List<Map<String, Object>> centers() { return mapper.listCenter(); }
    public List<Map<String, Object>> stores() { return mapper.listStore(); }
    public List<Map<String, Object>> vehicles() { return mapper.listVehicle(); }
    public List<Map<String, Object>> drivers() { return mapper.listDriver(); }
    public List<Map<String, Object>> routeTemplates() { return mapper.listRouteTemplate(); }
}
