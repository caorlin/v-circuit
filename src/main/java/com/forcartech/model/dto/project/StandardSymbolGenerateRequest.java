package com.forcartech.model.dto.project;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.util.List;
import java.util.Map;

/**
 * AI 生成符号几何请求（配合 multipart 文件上传使用）
 *
 * @author zyj
 * @date 2026/9/21
 */
@Data
@Schema(description = "生成符号几何请求")
public class StandardSymbolGenerateRequest implements Serializable {

    @Schema(description = "符号登记键，决定取色规范", requiredMode = Schema.RequiredMode.REQUIRED)
    private String symbolKey;

    @Schema(description = "符号中文名", requiredMode = Schema.RequiredMode.REQUIRED)
    private String symbolLabel;

    /**
     * 目标画框尺寸。**必须是 Double 不能是 Integer**：符号内置画框有小数
     * （fuse 14.17×22.68、circuit-relay 158.08×55.93、circuit-twisted 76.2×10.8），
     * 而 Jackson 默认 ACCEPT_FLOAT_AS_INT 会把小数**静默截断**成整数
     * （14.17 → 14），于是提示词拿到「14×22」而同一条消息里的 referenceElements
     * 是 14.17 坐标系 —— 指令自相矛盾，且生成结果与内置不同幅（节点按内置比例
     * 分配宽高、preserveAspectRatio="none"，会被拉伸）。
     * 提示词自带样例见 {@code PromptConstant} 的「样例 3 · fuse（入参 viewBoxWidth=14.17）」。
     */
    @Schema(description = "目标画框宽度，必须原样用作输出的 viewBox 宽度（支持小数）",
            requiredMode = Schema.RequiredMode.REQUIRED)
    private Double viewBoxWidth;

    @Schema(description = "目标画框高度，必须原样用作输出的 viewBox 高度（支持小数）",
            requiredMode = Schema.RequiredMode.REQUIRED)
    private Double viewBoxHeight;

    @Schema(description = "该符号当前生效的内置几何，仅用于比对结构、线宽与端点位置；"
            + "其中形如 {{stroke}} 的文本是渲染层占位符，不要照抄、也不要据此取色")
    private List<SymbolGeometryElement> referenceElements;

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * 几何元素：tag + attrs(+text)，口径同前端 parseSymbolGeometry 白名单
     */
    @Data
    @Schema(description = "几何元素")
    public static class SymbolGeometryElement implements Serializable {

        @Schema(description = "SVG 标签名")
        private String tag;

        @Schema(description = "标签属性表")
        private Map<String, Object> attrs;

        @Schema(description = "文本内容（仅 text 标签）")
        private String text;

        @Serial
        private static final long serialVersionUID = 1L;
    }
}