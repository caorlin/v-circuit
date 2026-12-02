package com.forcartech.service.circuit.impl;

import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.forcartech.model.entity.CircuitNodes;
import com.forcartech.service.circuit.CircuitNodesService;
import com.forcartech.mapper.circuit.CircuitNodesMapper;
import org.springframework.stereotype.Service;

/**
* @author damin
* @description 针对表【circuit_nodes(节点汇总表)】的数据库操作Service实现
* @createDate 2026-07-28 11:55:44
*/
@Service
public class CircuitNodesServiceImpl extends ServiceImpl<CircuitNodesMapper, CircuitNodes>
    implements CircuitNodesService{

}




