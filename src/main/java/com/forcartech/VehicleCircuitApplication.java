package com.forcartech;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableAsync;

/**
 * @author zyj
 * @date 2026/6/29 14:34
 * @description
 **/
@EnableAsync
@SpringBootApplication
@MapperScan(basePackages = "com.forcartech.mapper.*")
public class VehicleCircuitApplication {
    public static void main(String[] args) {
        SpringApplication.run(VehicleCircuitApplication.class, args);
    }
}
