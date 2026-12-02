package com.forcartech.common.core.split;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.forcartech.common.core.layout.engine.LayoutConstants;
import com.forcartech.common.core.split.model.SplitEdge;
import com.forcartech.common.core.split.model.SplitNode;
import com.forcartech.model.dto.circuit.diagram.SplitApplyRequest;
import lombok.extern.slf4j.Slf4j;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * L2 切图内核 · 唯一实现（服务 I6/I7/I8/I9、P0-15/16/17/18、防漂移 §4.8~4.12）。
 *
 * @author zyj
 * @date 2026/9/23
 * @description <b>{@code final} 且无接口</b>（杜绝出现第二个实现）：把「id 列表」变成「新图 JSON」。
 * 按 parts 逐组处理：节点集合（含电源共享注入 + 防御式过滤容器盒）→ 边归属（跨区补端子）→
 * 保险丝盒副本 → 坐标平移（内边距 40）→ {@code layout} 透传 + {@code manualSizes} 过滤 → 同形态回写。
 * <p><b>边归属</b>以<b>原始分区成员</b>为准（I6：电源节点按需注入，接电源的线仍只属于它所属的那张图，
 * 不复制进每张图）；<b>供电束（虚拟电源）按整束按需注入</b>：本区有边挂接才整束进，没挂接一根不进。
 * <p><b>跨区端子只补在「真实节点且不在本图」的那一端</b>：浮空端点（手画线束的坐标端点）与
 * 边引用端点（{@code harnessAttachRatio} 锚点）一律原样保留 —— 对它们补端子会画出
 * 「连到 其他分区」的假节点，且把电源束整束留在图外（真实主图上的回归案例）。
 * 挂在别的边上时由 {@link #selectEdges} 的等电位闭包把宿主边一起带进本图。
 * <p><b>不重排</b>：直接平移 + 透传 {@code layout}，绝不调用 {@code CircuitLayoutEngine}（I9）。
 * <p>常量：内边距 {@code 40}、端子尺寸 {@code 64×64}、偏移 {@code 150}-{@code 32}、
 * 盒外扩 {@code 24}、前缀 {@code __split_stub__}/{@code __split_box__}。
 */
@Slf4j
public final class CircuitGraphCutter {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    /** 坐标内边距 */
    private static final double PADDING = 40;
    /** 端子尺寸 */
    private static final double STUB_SIZE = 64;
    /** 沿对端方向偏移 */
    private static final double STUB_OFFSET = 150;
    /** 半尺寸（偏移后再减 32） */
    private static final double STUB_HALF = 32;
    /** 盒副本外接矩形四周外扩 */
    private static final double BOX_PADDING = 24;
    /** 端子前缀 */
    private static final String STUB_PREFIX = "__split_stub__";
    /** 盒副本前缀 */
    private static final String BOX_PREFIX = "__split_box__";
    /** 对面分区不在本批导出时的占位名 */
    private static final String OTHER_GROUP_NAME = "其他分区";

    /**
     * 按 parts 重切父图。
     *
     * @param source         父图中立模型
     * @param parts          分区列表（顺序 = 返回顺序）
     * @param groupNameByKey 节点 id → 分区名（可选，用于解析跨区端子「连到 xxx」的对面分区名；缺省时由 parts 推导）
     * @return 与 parts 一一对应的新图 JSON（与源图同形态）
     */
    public List<String> cut(SplitGraphSource source, List<SplitApplyRequest.SplitPart> parts,
                            Map<String, String> groupNameByKey) {
        SplitGraph graph = SplitGraph.of(source);
        SplitPowerIndex powerIndex = graph.powerIndex();
        SplitContainerIndex containerIndex = graph.containerIndex();

        // 节点 id → 分区名（解析「对面分区名」）
        LinkedHashMap<String, String> nodeToGroupName = new LinkedHashMap<>();
        if (groupNameByKey != null) {
            nodeToGroupName.putAll(groupNameByKey);
        }
        if (parts != null) {
            for (SplitApplyRequest.SplitPart part : parts) {
                if (part == null || part.getNodeIds() == null) {
                    continue;
                }
                for (String id : part.getNodeIds()) {
                    if (id != null) {
                        nodeToGroupName.putIfAbsent(id, part.getName());
                    }
                }
            }
        }

        List<String> results = new ArrayList<>();
        if (parts == null) {
            return results;
        }
        for (SplitApplyRequest.SplitPart part : parts) {
            results.add(cutOne(source, graph, powerIndex, containerIndex, part, nodeToGroupName));
        }
        return results;
    }

    // ------------------------------------------------------------------ 单组切图

    private String cutOne(SplitGraphSource source, SplitGraph graph, SplitPowerIndex powerIndex,
                          SplitContainerIndex containerIndex, SplitApplyRequest.SplitPart part,
                          Map<String, String> nodeToGroupName) {
        Map<String, SplitNode> sourceNodes = source.nodeMap();

        // 1) 解析请求 nodeIds：丢弃源图不存在的 id、保序去重
        List<String> nodeList = new ArrayList<>();
        Set<String> seen = new LinkedHashSet<>();
        if (part != null && part.getNodeIds() != null) {
            for (String id : part.getNodeIds()) {
                if (id == null || !sourceNodes.containsKey(id)) {
                    continue;
                }
                if (seen.add(id)) {
                    nodeList.add(id);
                }
            }
        }

        // 2) 电源共享注入（I6）
        //    2a) 先固化「原始分区成员」——它是<b>边归属的唯一依据</b>：
        //        电源虽按需注入各图，但接电源的那根线仍只属于它所属的那张图（I6：不复制进每张图）
        LinkedHashSet<String> partNodeSet = new LinkedHashSet<>(nodeList);
        Map<String, SplitEdge> edgeById = indexEdges(source);
        LinkedHashSet<String> partEdges = selectEdges(source, edgeById, partNodeSet, part, powerIndex);
        //    2b) 按需注入：只有本区确有导线接在该电源上才带上它，否则子图会多出一个悬空电源节点
        SplitSharedNodes.inject(nodeList, powerIndex, graph, partEdges, edgeById);

        // 3) 防御式过滤容器盒（I8）
        LinkedHashSet<String> nodeSet = new LinkedHashSet<>();
        for (String id : nodeList) {
            if (!containerIndex.isContainer(id)) {
                nodeSet.add(id);
            }
        }

        // 4) 节点集合：源顺序保留，raw 原样复制（含 data/ports/position/size）
        List<SplitNode> outNodes = new ArrayList<>();
        for (SplitNode node : source.nodes()) {
            if (nodeSet.contains(node.id())) {
                outNodes.add(node);
            }
        }

        // 5) 边归属 + 跨区端子
        //    5a) 选中：一端是<b>原始分区节点</b> ∪ 前端显式带的边 id ∪ 供电束共享边（虚拟电源，整束按需：有挂接才进）；
        //        判定集用「本区自有边」（节点相接 ∪ 显式传入），与 plan 侧同源；前置是口径选择，非技术必需
        //    5b) 等电位闭包：本区边若「挂在另一条边上」（端点 cell 是边 id，如 harnessAttachRatio 锚点），
        //        必须把宿主边一起带进本图 —— 只向下带宿主，不向上把宿主上的全部接线拉进来，
        //        否则供电束会把整张图吞进每一张子图。
        //    5c) 补端子：<b>只有「另一端是真实节点且不在本图」才补 {@code __split_stub__}</b>；
        //        浮空端点（坐标）与边引用端点原样保留 —— 对它们补端子会画出「连到 其他分区」的假节点。
        LinkedHashSet<String> selected = new LinkedHashSet<>(partEdges);

        int[] stubSeq = {0};
        int skippedAnchorOnly = 0;
        List<SplitEdge> outEdges = new ArrayList<>();
        List<SplitNode> stubs = new ArrayList<>();
        for (SplitEdge edge : source.edges()) {
            if (!selected.contains(edge.id())) {
                continue;
            }
            Endpoint sourceEnd = classify(edge.sourceCell(), edge.freeSource(), sourceNodes, nodeSet);
            Endpoint targetEnd = classify(edge.targetCell(), edge.freeTarget(), sourceNodes, nodeSet);
            if (!sourceEnd.stubNeeded && !targetEnd.stubNeeded) {
                outEdges.add(edge);
                continue;
            }
            // 两端都要改接 = 这条线整条不属于本图（防御：显式传了别的分区的边 id）
            if (sourceEnd.stubNeeded && targetEnd.stubNeeded) {
                continue;
            }
            Endpoint present = sourceEnd.stubNeeded ? targetEnd : sourceEnd;
            Endpoint missing = sourceEnd.stubNeeded ? sourceEnd : targetEnd;
            // 保留端不是本图真实节点（浮空端点 / 边引用）→ 端子无处落，这条线不属于本图
            if (!present.realNode) {
                skippedAnchorOnly++;
                continue;
            }
            String stubId = STUB_PREFIX + edge.id() + "__" + (++stubSeq[0]);
            String oppositeName = nodeToGroupName.getOrDefault(missing.cell, OTHER_GROUP_NAME);
            stubs.add(buildStub(source, edge, stubId, present.cell, missing.cell, oppositeName));
            outEdges.add(sourceEnd.stubNeeded ? edge.withSourceStub(stubId) : edge.withTargetStub(stubId));
        }

        // 6) 保险丝盒副本（仅当本区盒内元件非空）
        int[] boxSeq = {0};
        List<SplitNode> boxCopies = new ArrayList<>();
        LinkedHashMap<String, String> idRemap = new LinkedHashMap<>();
        for (String boxId : containerIndex.containerIds()) {
            List<String> members = containerIndex.membersOf(boxId);
            List<String> inPart = new ArrayList<>();
            for (String member : members) {
                if (nodeSet.contains(member)) {
                    inPart.add(member);
                }
            }
            if (inPart.isEmpty()) {
                continue;
            }
            String copyId = BOX_PREFIX + boxId + "__" + (++boxSeq[0]);
            boxCopies.add(buildBoxCopy(source, source.node(boxId), copyId, inPart, inPart.size() == members.size()));
            idRemap.put(boxId, copyId);
        }

        // 7) 坐标平移：内容最小 x/y → 40（I9）
        List<SplitNode> content = new ArrayList<>(outNodes);
        content.addAll(stubs);
        content.addAll(boxCopies);
        List<SplitNode> translated = translate(content, PADDING);

        // 8) manualSizes 过滤（盒原盒条目改挂到副本 id）
        JsonNode manualSizes = filterManualSizes(source.manualSizesNode(), translated, idRemap);

        // 9) 同形态回写（layout 由源 raw 透传）
        if (skippedAnchorOnly > 0) {
            log.warn("切图跳过 {} 条「一端接别区节点、另一端是浮空/边引用」的线,分区={}",
                    skippedAnchorOnly, part == null ? null : part.getName());
        }
        log.info("切图完成,分区={},节点数={},边数={},端子数={},盒副本数={}",
                part == null ? null : part.getName(), translated.size(), outEdges.size(), stubs.size(), boxCopies.size());
        return source.writeBack(translated, outEdges, manualSizes);
    }

    // ------------------------------------------------------------------ 端子

    private SplitNode buildStub(SplitGraphSource source, SplitEdge edge, String stubId,
                                String presentCell, String missingCell, String oppositeName) {
        double[] ownCenter = centerOf(source.node(presentCell));
        double[] otherCenter = centerOf(source.node(missingCell));
        double cx = ownCenter == null ? 0 : ownCenter[0];
        double cy = ownCenter == null ? 0 : ownCenter[1];
        double ux = 0;
        double uy = -1;
        if (ownCenter != null && otherCenter != null) {
            double dx = otherCenter[0] - cx;
            double dy = otherCenter[1] - cy;
            double len = Math.hypot(dx, dy);
            if (len > 1e-6) {
                ux = dx / len;
                uy = dy / len;
            }
        }
        double x = cx + ux * STUB_OFFSET - STUB_HALF;
        double y = cy + uy * STUB_OFFSET - STUB_HALF;

        String label = "连到 " + oppositeName;
        ObjectNode raw = MAPPER.createObjectNode();
        raw.put("id", stubId);
        raw.put("shape", LayoutConstants.SHAPE_TERMINAL);
        raw.put("zIndex", 1);
        ObjectNode size = MAPPER.createObjectNode();
        size.put("width", (int) STUB_SIZE);
        size.put("height", (int) STUB_SIZE);
        raw.set("size", size);
        ObjectNode data = MAPPER.createObjectNode();
        data.put("id", stubId);
        data.put("type", "TERMINAL");
        data.put("label", label);
        data.put("name", label);
        data.put("componentNumber", "");
        data.put("pinNumber", "");
        data.put("crossRef", oppositeName);
        String wireNumber = wireNumberOf(edge);
        if (wireNumber != null) {
            data.put("wireNumber", wireNumber);
        }
        raw.set("data", data);

        return new SplitNode(stubId, LayoutConstants.SHAPE_TERMINAL, LayoutConstants.SHAPE_TERMINAL,
                label, label, "", "TERMINAL", x, y, STUB_SIZE, STUB_SIZE, List.of(), raw);
    }

    // ------------------------------------------------------------------ 盒副本

    /**
     * 构造保险丝盒副本（I8、§4.9-D）。
     *
     * <p>id = {@code __split_box__<原盒id>__<序号>}；{@code zIndex=0}；{@code data} 以原盒为底 +
     * {@code {id:副本id, copiedFrom:原盒id}}。
     * <p>位置/尺寸：<b>整盒元件同在本区</b>时沿用原盒位置与尺寸（不缩放）；
     * 否则取「本区盒内元件外接矩形」四周各 {@link #BOX_PADDING}(24)px。
     * 坐标均为<b>源坐标系</b>，随 ⑦ 的统一平移一起移动，保证与区内其他节点不错位。
     *
     * @param source        源图（取成员几何）
     * @param box           原盒节点
     * @param copyId        副本 id
     * @param members       本区内的盒内元件 id（保序）
     * @param allInThisPart 是否整盒元件都在本区
     */
    private SplitNode buildBoxCopy(SplitGraphSource source, SplitNode box, String copyId,
                                   List<String> members, boolean allInThisPart) {
        if (box == null) {
            return new SplitNode(copyId, LayoutConstants.SHAPE_FUSE_BOX, "fuse-box", "", "", "", null,
                    null, null, null, null, List.of(), MAPPER.createObjectNode());
        }
        double x = box.x() == null ? 0 : box.x();
        double y = box.y() == null ? 0 : box.y();
        double width = box.width() == null ? 0 : box.width();
        double height = box.height() == null ? 0 : box.height();
        if (!allInThisPart) {
            double[] computed = computedBoxBounds(source, members);
            if (computed != null) {
                x = computed[0];
                y = computed[1];
                width = computed[2];
                height = computed[3];
            }
        }
        ObjectNode raw = box.raw() != null && box.raw().isObject()
                ? ((ObjectNode) box.raw()).deepCopy()
                : MAPPER.createObjectNode();
        raw.put("id", copyId);
        raw.put("zIndex", 0);
        ObjectNode data = raw.get("data") != null && raw.get("data").isObject()
                ? ((ObjectNode) raw.get("data")).deepCopy()
                : MAPPER.createObjectNode();
        data.put("id", copyId);
        data.put("copiedFrom", box.id());
        raw.set("data", data);
        return new SplitNode(copyId, box.shape(), box.normalizedShape(), box.label(), box.name(),
                box.componentNumber(), box.dataType(), x, y, width, height, box.ports(), raw);
    }

    /**
     * 本区盒内元件外接矩形四周各外扩 {@link #BOX_PADDING}(24)px。
     *
     * @param source  源图
     * @param members 本区盒内元件 id（保序）
     * @return {@code [x, y, width, height]}（源坐标系）；成员全无坐标时返回 {@code null}
     */
    private double[] computedBoxBounds(SplitGraphSource source, List<String> members) {
        double minX = Double.POSITIVE_INFINITY;
        double minY = Double.POSITIVE_INFINITY;
        double maxX = Double.NEGATIVE_INFINITY;
        double maxY = Double.NEGATIVE_INFINITY;
        boolean any = false;
        for (String memberId : members) {
            SplitNode member = source.node(memberId);
            if (member == null || member.x() == null || member.y() == null) {
                continue;
            }
            double w = member.width() == null ? 0 : member.width();
            double h = member.height() == null ? 0 : member.height();
            minX = Math.min(minX, member.x());
            minY = Math.min(minY, member.y());
            maxX = Math.max(maxX, member.x() + w);
            maxY = Math.max(maxY, member.y() + h);
            any = true;
        }
        if (!any) {
            return null;
        }
        return new double[]{
                minX - BOX_PADDING,
                minY - BOX_PADDING,
                (maxX - minX) + 2 * BOX_PADDING,
                (maxY - minY) + 2 * BOX_PADDING};
    }

    // ------------------------------------------------------------------ 工具

    /**
     * 边 id → 边（重复 id 保留首个，保源顺序）。
     */
    private static Map<String, SplitEdge> indexEdges(SplitGraphSource source) {
        LinkedHashMap<String, SplitEdge> map = new LinkedHashMap<>();
        for (SplitEdge edge : source.edges()) {
            map.putIfAbsent(edge.id(), edge);
        }
        return map;
    }

    /**
     * 本分区的边集合：节点相接 ∪ 显式传入 ∪ 供电束<b>整束按需</b>共享边，再做「向下带宿主边」的等电位闭包。
     *
     * <p><b>供电束按需判定用「本区自有边集合」</b>（节点相接 ∪ 显式传入），必须与 plan 侧
     * {@code SplitPlanAssembler.toGroupVo} 用 {@code draft.edgeIds()}（同样是「本组自有边」，不含闭包
     * 扩展出的宿主）<b>同源</b>，否则 plan 回报的 {@code edgeIds} 与 apply 产物会不一致。
     * 放在闭包之前是<b>口径选择，不是技术必需</b>：闭包后再判同样能命中（{@link SplitSharedNodes}
     * 的 {@code touchesFeed} 有「边本身是束内边即算挂接」分支兜住），已实测。唯一会产生差异的是
     * 「链式锚点（node→edge→feed）且 {@code part.edgeIds} 未带中间宿主」——那时前置判定会少注入，
     * 而正常流程 plan 必带中间宿主，故不可达。
     *
     * <p>闭包只沿「端点 cell 指向另一条边」这一个方向走：本区的接线必须把它挂的那根线（宿主）
     * 一起带进图，否则子图里会出现悬空引用；反过来把宿主上的全部接线拉进来，会让供电束
     * 把整张主图吞进每一张子图。
     */
    private LinkedHashSet<String> selectEdges(SplitGraphSource source, Map<String, SplitEdge> edgeById,
                                              Set<String> partNodeSet, SplitApplyRequest.SplitPart part,
                                              SplitPowerIndex powerIndex) {
        Map<String, SplitNode> sourceNodes = source.nodeMap();
        LinkedHashSet<String> selected = new LinkedHashSet<>();
        for (SplitEdge edge : source.edges()) {
            if (partNodeSet.contains(edge.sourceCell()) || partNodeSet.contains(edge.targetCell())) {
                selected.add(edge.id());
            }
        }
        if (part != null && part.getEdgeIds() != null) {
            for (String id : part.getEdgeIds()) {
                if (id != null && edgeById.containsKey(id)) {
                    selected.add(id);
                }
            }
        }
        // 供电束整束按需：判定集 = 本区自有边集合（与 plan 侧 toGroupVo 同源，不含闭包扩展出的宿主）
        selected.addAll(SplitSharedNodes.sharedEdgeIds(powerIndex, new LinkedHashSet<>(selected), edgeById));

        LinkedHashSet<String> frontier = new LinkedHashSet<>(selected);
        while (!frontier.isEmpty()) {
            LinkedHashSet<String> next = new LinkedHashSet<>();
            for (String id : frontier) {
                SplitEdge edge = edgeById.get(id);
                if (edge == null) {
                    continue;
                }
                for (String cell : new String[]{edge.sourceCell(), edge.targetCell()}) {
                    if (cell == null || sourceNodes.containsKey(cell) || !edgeById.containsKey(cell)) {
                        continue;
                    }
                    if (selected.add(cell)) {
                        next.add(cell);
                    }
                }
            }
            frontier = next;
        }
        return selected;
    }

    /**
     * 端点分类：浮空（坐标）/ 挂在另一条边上 / 本图节点 / 别区节点（需补端子）。
     */
    private static Endpoint classify(String cell, boolean floating,
                                     Map<String, SplitNode> sourceNodes, Set<String> nodeSet) {
        if (floating || !sourceNodes.containsKey(cell)) {
            return new Endpoint(cell, false, false);
        }
        if (nodeSet.contains(cell)) {
            return new Endpoint(cell, false, true);
        }
        return new Endpoint(cell, true, true);
    }

    /**
     * 端点分类结果。
     *
     * @param cell       端点 cell
     * @param stubNeeded 是否需要补 {@code __split_stub__}（仅「别区真实节点」为 true）
     * @param realNode   是否是源图里的真实节点（浮空与边引用均为 false）
     */
    private record Endpoint(String cell, boolean stubNeeded, boolean realNode) {
    }

    /**
     * 内容最小 x/y 平移到 {@code padding}（仅对有坐标者）。
     */
    private List<SplitNode> translate(List<SplitNode> nodes, double padding) {
        double minX = Double.POSITIVE_INFINITY;
        double minY = Double.POSITIVE_INFINITY;
        for (SplitNode node : nodes) {
            if (node.x() != null && node.y() != null) {
                minX = Math.min(minX, node.x());
                minY = Math.min(minY, node.y());
            }
        }
        if (!Double.isFinite(minX) || !Double.isFinite(minY)) {
            return new ArrayList<>(nodes);
        }
        double dx = padding - minX;
        double dy = padding - minY;
        List<SplitNode> result = new ArrayList<>();
        for (SplitNode node : nodes) {
            if (node.x() == null || node.y() == null) {
                result.add(node);
                continue;
            }
            result.add(new SplitNode(node.id(), node.shape(), node.normalizedShape(), node.label(),
                    node.name(), node.componentNumber(), node.dataType(),
                    node.x() + dx, node.y() + dy, node.width(), node.height(), node.ports(), node.raw()));
        }
        return result;
    }

    private JsonNode filterManualSizes(JsonNode manual, List<SplitNode> outNodes, Map<String, String> idRemap) {
        if (manual == null || !manual.isObject() || manual.isEmpty()) {
            return null;
        }
        Set<String> outIds = new LinkedHashSet<>();
        for (SplitNode node : outNodes) {
            outIds.add(node.id());
        }
        ObjectNode filtered = MAPPER.createObjectNode();
        Iterator<Map.Entry<String, JsonNode>> fields = manual.fields();
        while (fields.hasNext()) {
            Map.Entry<String, JsonNode> entry = fields.next();
            String sourceId = entry.getKey();
            String destId = idRemap.getOrDefault(sourceId, sourceId);
            if (outIds.contains(destId)) {
                filtered.set(destId, entry.getValue());
            }
        }
        return filtered.isEmpty() ? null : filtered;
    }

    private static double[] centerOf(SplitNode node) {
        if (node == null || node.x() == null || node.y() == null) {
            return null;
        }
        double width = node.width() == null ? 0 : node.width();
        double height = node.height() == null ? 0 : node.height();
        return new double[]{node.x() + width / 2, node.y() + height / 2};
    }

    /**
     * 取导线线号（优先 {@code data.wireNumber}，退回 {@code labels[0].attrs.label.text}）。
     *
     * <p>包内共享：跨区端子 {@code data.wireNumber} 与 {@code SplitPlanAssembler} 的
     * {@code sampleWires} 都用这一处口径，避免两处各写一遍导致漂移。
     *
     * @param edge 边
     * @return 线号；取不到返回 {@code null}
     */
    static String wireNumberOf(SplitEdge edge) {
        if (edge == null) {
            return null;
        }
        JsonNode raw = edge.raw();
        JsonNode data = raw == null ? null : raw.get("data");
        if (data != null && data.isObject()) {
            JsonNode wireNumber = data.get("wireNumber");
            if (wireNumber != null && wireNumber.isValueNode()) {
                return wireNumber.asText();
            }
        }
        JsonNode labels = edge.labelsRaw() != null ? edge.labelsRaw() : (raw == null ? null : raw.get("labels"));
        if (labels != null && labels.isArray() && !labels.isEmpty()) {
            JsonNode text = labels.get(0).path("attrs").path("label").path("text");
            if (text.isValueNode()) {
                return text.asText();
            }
        }
        return null;
    }
}
