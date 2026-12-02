package com.forcartech.common.core.split;

import com.forcartech.common.core.split.model.SplitConflict;
import com.forcartech.common.core.split.model.SplitNode;
import com.forcartech.model.dto.circuit.diagram.SplitPlanRequest;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * L1 共用 · 关键词命中收集与归属裁决（服务 I4、I10，被 KEYWORD / FUNCTION / AI 种子三类复用）。
 *
 * @author zyj
 * @date 2026/9/24
 * @description M4 从 {@link CircuitTracePlanner} 里抽出来，供 {@link FunctionSystemPlanner} 复用：
 * 两者<b>只有追踪口径不同</b>（回路穿透 vs 公共节点不穿透），命中与裁决必须同源，否则
 * 「同一个关键词在两种策略下认领到不同元件」就是口径漂移。
 * <ul>
 *   <li>规则清洗：关键词 trim + 去重，空词规则丢弃；分区名空则「第 N 部分」；</li>
 *   <li>种子收集：命中元件剔除电源/搭铁（不可当种子），插件端子可当种子（I4）；</li>
 *   <li>归属裁决：完全等于(分数) &gt; 关键词更长 &gt; 规则顺序靠前（可复现，I10）。</li>
 * </ul>
 * 确定性：全程 {@code LinkedHashMap}/{@code LinkedHashSet}，严禁 HashMap/HashSet 迭代序。
 */
public final class SplitKeywordArbiter {

    private SplitKeywordArbiter() {
    }

    /**
     * 清洗后的规则（保序，{@code index} = 原始下标，用于裁决平手时的「规则靠前优先」）。
     */
    public record Rule(int index, String name, List<String> keywords) {
    }

    /**
     * 一次命中记录。
     */
    public record Hit(int ruleIndex, String ruleName, String keyword, int score) {
    }

    /**
     * 命中收集结果。
     *
     * @param nodeHits              元件 → 命中列表（保序）
     * @param keywordHitsByRule     规则 → 关键词 → 命中元件（保序）
     * @param matchedKeywordsByRule 规则 → 真正命中的关键词（保序）
     * @param unmatchedKeywords     一个元件都没匹配到的关键词（保序）
     */
    public record MatchResult(LinkedHashMap<String, List<Hit>> nodeHits,
                              LinkedHashMap<Integer, LinkedHashMap<String, List<String>>> keywordHitsByRule,
                              LinkedHashMap<Integer, List<String>> matchedKeywordsByRule,
                              List<String> unmatchedKeywords) {
    }

    /**
     * 归属裁决结果。
     *
     * @param ownerKeyByNode 元件 → 归属 key（{@code rule:<下标>}）
     * @param conflicts      跨规则冲突（同一元件命中多条规则）
     */
    public record Arbitration(LinkedHashMap<String, String> ownerKeyByNode, List<SplitConflict> conflicts) {
    }

    /**
     * 规则清洗：关键词 trim、去空、保序去重；无剩余关键词的规则丢弃。
     */
    public static List<Rule> cleanRules(List<SplitPlanRequest.SplitRule> rawRules) {
        List<Rule> result = new ArrayList<>();
        if (rawRules == null) {
            return result;
        }
        for (int i = 0; i < rawRules.size(); i++) {
            SplitPlanRequest.SplitRule rule = rawRules.get(i);
            if (rule == null) {
                continue;
            }
            List<String> keywords = cleanKeywords(rule.getKeywords());
            if (keywords.isEmpty()) {
                continue;
            }
            String rawName = rule.getName();
            String name = (rawName == null || rawName.isBlank()) ? ("第" + (i + 1) + "部分") : rawName.trim();
            result.add(new Rule(i, name, keywords));
        }
        return result;
    }

    /**
     * 命中收集：逐规则逐关键词扫全图（跳过不可当种子的电源/搭铁，I4）。
     */
    public static MatchResult collect(SplitGraph graph, List<Rule> rules) {
        LinkedHashMap<String, List<Hit>> nodeHits = new LinkedHashMap<>();
        LinkedHashMap<Integer, LinkedHashMap<String, List<String>>> keywordHitsByRule = new LinkedHashMap<>();
        LinkedHashMap<Integer, List<String>> matchedKeywordsByRule = new LinkedHashMap<>();
        List<String> unmatched = new ArrayList<>();
        SplitBoundary boundary = graph.boundary();

        for (Rule rule : rules) {
            LinkedHashMap<String, List<String>> keywordHits = new LinkedHashMap<>();
            List<String> matched = new ArrayList<>();
            for (String keyword : rule.keywords()) {
                List<String> hits = new ArrayList<>();
                for (String nodeId : graph.nodeIds()) {
                    if (boundary.isNonSeedBoundary(nodeId)) {
                        continue;
                    }
                    SplitNode node = graph.source().node(nodeId);
                    int score = KeywordMatcher.matchScore(keyword, node);
                    if (score > 0) {
                        hits.add(nodeId);
                        nodeHits.computeIfAbsent(nodeId, k -> new ArrayList<>())
                                .add(new Hit(rule.index(), rule.name(), keyword, score));
                    }
                }
                keywordHits.put(keyword, hits);
                if (hits.isEmpty()) {
                    unmatched.add(keyword);
                } else {
                    matched.add(keyword);
                }
            }
            keywordHitsByRule.put(rule.index(), keywordHits);
            matchedKeywordsByRule.put(rule.index(), matched);
        }
        return new MatchResult(nodeHits, keywordHitsByRule, matchedKeywordsByRule, unmatched);
    }

    /**
     * 归属裁决：完全等于(分数) &gt; 关键词更长 &gt; 规则顺序靠前。
     */
    public static Arbitration arbitrate(SplitGraph graph, MatchResult match) {
        LinkedHashMap<String, String> ownerKeyByNode = new LinkedHashMap<>();
        List<SplitConflict> conflicts = new ArrayList<>();
        for (Map.Entry<String, List<Hit>> entry : match.nodeHits().entrySet()) {
            String nodeId = entry.getKey();
            List<Hit> hits = entry.getValue();
            Set<Integer> rules = new LinkedHashSet<>();
            Hit best = null;
            for (Hit hit : hits) {
                rules.add(hit.ruleIndex());
                if (best == null || better(hit, best)) {
                    best = hit;
                }
            }
            ownerKeyByNode.put(nodeId, "rule:" + best.ruleIndex());
            if (rules.size() >= 2) {
                List<SplitConflict.Hit> detail = new ArrayList<>();
                for (Hit hit : hits) {
                    detail.add(new SplitConflict.Hit(hit.keyword(), hit.ruleIndex(), hit.ruleName()));
                }
                SplitNode node = graph.source().node(nodeId);
                conflicts.add(new SplitConflict(nodeId, node == null ? nodeId : node.displayLabel(),
                        detail, "rule:" + best.ruleIndex(), best.ruleName()));
            }
        }
        return new Arbitration(ownerKeyByNode, conflicts);
    }

    /**
     * 裁决优先级：完全等于(分数) &gt; 关键词更长 &gt; 规则顺序靠前。
     */
    private static boolean better(Hit candidate, Hit current) {
        if (candidate.score() != current.score()) {
            return candidate.score() > current.score();
        }
        int candidateLength = candidate.keyword().length();
        int currentLength = current.keyword().length();
        if (candidateLength != currentLength) {
            return candidateLength > currentLength;
        }
        return candidate.ruleIndex() < current.ruleIndex();
    }

    /**
     * 关键词清洗：trim、去空、保序去重。
     */
    private static List<String> cleanKeywords(List<String> keywords) {
        List<String> result = new ArrayList<>();
        if (keywords == null) {
            return result;
        }
        Set<String> seen = new LinkedHashSet<>();
        for (String keyword : keywords) {
            if (keyword == null) {
                continue;
            }
            String trimmed = keyword.trim();
            if (trimmed.isEmpty()) {
                continue;
            }
            if (seen.add(trimmed)) {
                result.add(trimmed);
            }
        }
        return result;
    }
}
