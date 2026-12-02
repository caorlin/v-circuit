package com.forcartech.common.core.split.digest;

import java.util.List;

/**
 * 摘要 · 电源项（服务 §2.1.1、I13）。
 *
 * @author zyj
 * @date 2026/9/24
 * @param id    电源图元 id
 * @param shape 归一后 shape（{@code circuit-power} / {@code circuit-power-box}）
 * @param rails 供电轨（按 {@code row} 升序）
 */
public record SplitDigestPower(String id, String shape, List<Rail> rails) {

    /**
     * 紧凑构造器：{@code rails} 兜底不可变。
     */
    public SplitDigestPower {
        rails = rails == null ? List.of() : List.copyOf(rails);
    }

    /**
     * 供电轨（一行 = 一个电源端口行）。
     *
     * @param row   行号
     * @param label 线号（{@code data.labels[row-1]}，空退 {@code 第i行}）
     * @param ports 该行端口 id 列表
     * @param wires 接入该行端口的导线条数
     */
    public record Rail(int row, String label, List<String> ports, int wires) {

        /**
         * 紧凑构造器：{@code ports} 兜底不可变。
         */
        public Rail {
            ports = ports == null ? List.of() : List.copyOf(ports);
        }
    }
}
