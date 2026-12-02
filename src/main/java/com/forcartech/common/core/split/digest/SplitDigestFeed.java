package com.forcartech.common.core.split.digest;

import java.util.List;

/**
 * 摘要 · 供电束项（虚拟电源，服务 §2.1.1、I13）。
 *
 * @author zyj
 * @date 2026/9/24
 * @param harnessId 线束分组 id（{@code data.harnessId}）
 * @param rows      各行（{@code label} = 线号，行序按 y 升序）
 */
public record SplitDigestFeed(String harnessId, List<SplitDigestPower.Rail> rows) {

    /**
     * 紧凑构造器：{@code rows} 兜底不可变。
     */
    public SplitDigestFeed {
        rows = rows == null ? List.of() : List.copyOf(rows);
    }
}
