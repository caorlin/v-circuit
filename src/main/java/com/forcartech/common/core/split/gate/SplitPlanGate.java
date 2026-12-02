package com.forcartech.common.core.split.gate;

import com.forcartech.common.core.split.SplitGraph;
import com.forcartech.common.core.split.SplitPublicNodes;
import com.forcartech.common.core.split.model.SplitGroupDraft;
import com.forcartech.model.dto.graph.x6.ValidationError;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * 拆分计划闸门 G1–G6（服务 §2.3、§5.4，S8，I1/I10）。
 *
 * @author zyj
 * @date 2026/9/24
 * @description <b>G1–G6 只此一处实现</b>（双入口 {@code SplitPlanGateTool.validate} 与
 * {@code @Tool validateSplitPlan} 都调本类的 {@link #validate}）。
 * <ul>
 *   <li><b>G1 覆盖率</b>（rule=1）：分区并集（去重）须 == {@code totalNodes}；</li>
 *   <li><b>G2 回路完整性</b>（rule=2）：任一回路单元不得被劈到两组；</li>
 *   <li><b>G3 组数</b>（rule=3）：1 ≤ parts ≤ 20；</li>
 *   <li><b>G4 组规模</b>（rule=4）：每组元件数 ∈ [p10,p90]；</li>
 *   <li><b>G5 id 合法性</b>（rule=5）：每个 nodeId/edgeId 必须存在于父图；</li>
 *   <li><b>G6 重叠</b>（rule=6）：任一元件不得同时出现在两个分区。</li>
 * </ul>
 * 纯函数：零 DB、零模型；可被单元测试直接 {@code new} 调用。
 */
@Component
public final class SplitPlanGate {

    /** 分区数硬上限（与 apply 契约一致） */
    private static final int MAX_PARTS = 20;

    /**
     * 校验（G1–G6 一份实现）。
     *
     * @param draft 展开后的计划草案
     * @param ctx   父图上下文（null 时无法判定，返回通过，避免误报）
     * @return 闸门报告
     */
    public GateReport validate(SplitPlanDraft draft, SplitPlanGateContext ctx) {
        if (ctx == null) {
            return GateReport.ok();
        }
        List<SplitGroupDraft> parts = draft == null ? List.of() : draft.parts();
        List<ValidationError> violations = new ArrayList<>();

        g1Coverage(parts, ctx, violations);
        g2UnitAtomicity(parts, ctx, violations);
        g3GroupCount(parts, violations);
        g4GroupSize(parts, ctx, violations);
        g5IdLegality(parts, ctx, violations);
        g6Overlap(parts, ctx, violations);

        return violations.isEmpty() ? GateReport.ok() : GateReport.fail(violations);
    }

    // ------------------------------------------------------------------ G1 覆盖率

    private void g1Coverage(List<SplitGroupDraft> parts, SplitPlanGateContext ctx, List<ValidationError> violations) {
        LinkedHashSet<String> covered = new LinkedHashSet<>();
        for (SplitGroupDraft part : parts) {
            for (String nodeId : safe(part.nodeIds())) {
                if (ctx.validNodeIds().contains(nodeId)) {
                    covered.add(nodeId);
                }
            }
        }
        if (covered.size() != ctx.totalNodes()) {
            int missing = ctx.totalNodes() - covered.size();
            violations.add(ValidationError.of(1, "$.parts",
                    "覆盖率不足：已分组 " + covered.size() + " / 共 " + ctx.totalNodes()
                            + "（缺 " + missing + " 个元件）"));
        }
    }

    // ------------------------------------------------------------------ G2 回路完整性

    private void g2UnitAtomicity(List<SplitGroupDraft> parts, SplitPlanGateContext ctx, List<ValidationError> violations) {
        List<Set<String>> units = ctx.units();
        for (int k = 0; k < units.size(); k++) {
            Set<String> unit = units.get(k);
            if (unit == null || unit.isEmpty()) {
                continue;
            }
            List<String> hitKeys = new ArrayList<>();
            for (SplitGroupDraft part : parts) {
                Set<String> members = new LinkedHashSet<>(safe(part.nodeIds()));
                for (String member : unit) {
                    if (members.contains(member)) {
                        hitKeys.add(part.key());
                        break;
                    }
                }
            }
            if (hitKeys.size() >= 2) {
                violations.add(ValidationError.of(2, "$.units[" + k + "]",
                        "回路单元 U" + (k + 1) + " 被切到多个分区（分区 " + String.join(" / ", hitKeys) + "）"));
            }
        }
    }

    // ------------------------------------------------------------------ G3 组数

    private void g3GroupCount(List<SplitGroupDraft> parts, List<ValidationError> violations) {
        int count = parts.size();
        if (count < 1 || count > MAX_PARTS) {
            violations.add(ValidationError.of(3, "$.parts",
                    "分区数越界（" + count + "，需 1.." + MAX_PARTS + "）", "1.." + MAX_PARTS));
        }
    }

    // ------------------------------------------------------------------ G4 组规模

    private void g4GroupSize(List<SplitGroupDraft> parts, SplitPlanGateContext ctx, List<ValidationError> violations) {
        for (int i = 0; i < parts.size(); i++) {
            SplitGroupDraft part = parts.get(i);
            int size = new LinkedHashSet<>(safe(part.nodeIds())).size();
            if (size < ctx.p10() || size > ctx.p90()) {
                violations.add(ValidationError.of(4, "$.parts[" + i + "]",
                        "分区 " + part.key() + " 规模越界（" + size + " 元件，合理区间 ["
                                + ctx.p10() + "," + ctx.p90() + "]），建议合并/再拆",
                        "[" + ctx.p10() + "," + ctx.p90() + "] (" + ctx.sizeBandSource() + ")"));
            }
        }
    }

    // ------------------------------------------------------------------ G5 id 合法性

    private void g5IdLegality(List<SplitGroupDraft> parts, SplitPlanGateContext ctx, List<ValidationError> violations) {
        Set<String> validEdges = ctx.validEdgeIds();
        for (int i = 0; i < parts.size(); i++) {
            SplitGroupDraft part = parts.get(i);
            for (String nodeId : safe(part.nodeIds())) {
                if (!ctx.validNodeIds().contains(nodeId)) {
                    violations.add(ValidationError.of(5, "$.parts[" + i + "]", "引用了不存在的 id：" + nodeId));
                }
            }
            for (String edgeId : safe(part.edgeIds())) {
                if (!validEdges.contains(edgeId)) {
                    violations.add(ValidationError.of(5, "$.parts[" + i + "]", "引用了不存在的 id：" + edgeId));
                }
            }
        }
    }

    // ------------------------------------------------------------------ G6 重叠

    private void g6Overlap(List<SplitGroupDraft> parts, SplitPlanGateContext ctx, List<ValidationError> violations) {
        // M4：公共节点（电源 / 搭铁 / 插件端子 / 绞接点 / 保险丝盒）本就允许各分区各放一份副本
        // （否则子图读不通），只有非公共元件的重复出现才算「重叠」
        Set<String> publicIds = publicIdsOf(ctx);
        LinkedHashMap<String, Integer> owner = new LinkedHashMap<>();
        LinkedHashSet<String> reported = new LinkedHashSet<>();
        for (int i = 0; i < parts.size(); i++) {
            SplitGroupDraft part = parts.get(i);
            for (String nodeId : new LinkedHashSet<>(safe(part.nodeIds()))) {
                if (publicIds.contains(nodeId)) {
                    continue;
                }
                Integer prev = owner.get(nodeId);
                if (prev == null) {
                    owner.put(nodeId, i);
                } else if (reported.add(nodeId)) {
                    violations.add(ValidationError.of(6, "$.parts[" + i + "]",
                            "元件 " + nodeId + " 同时出现在分区 "
                                    + parts.get(prev).key() + " / " + part.key()));
                }
            }
        }
    }

    /**
     * 父图的公共节点集合（G6 排除用）；无图上下文时退化为空集（不排除，保持旧行为）。
     */
    private static Set<String> publicIdsOf(SplitPlanGateContext ctx) {
        SplitGraph graph = ctx == null ? null : ctx.graph();
        return graph == null ? Set.of() : SplitPublicNodes.of(graph).ids();
    }

    private static List<String> safe(List<String> list) {
        return list == null ? List.of() : list;
    }
}
