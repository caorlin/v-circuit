package com.forcartech.model.dto.project;

import com.fasterxml.jackson.annotation.JsonInclude;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.math.BigDecimal;

/**
 * 保存形状样式（tokens 差集）请求
 *
 * @author zyj
 * @date 2026/9/21
 */
@Data
@Schema(description = "保存形状样式请求")
public class StandardShapeStyleSaveRequest implements Serializable {

    @Schema(description = "形状类型键：circuit-component/circuit-power-box/circuit-component-incomplete/"
            + "fuse_box/circuit-ground/circuit-terminal/circuit-twisted/circuit-power",
            requiredMode = Schema.RequiredMode.REQUIRED)
    private String shapeKey;

    @Schema(description = "样式差异集：仅含与默认不同的字段，缺省字段=走默认；空对象=删除该形状覆盖",
            requiredMode = Schema.RequiredMode.REQUIRED)
    private ShapeTokens tokens;

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * 形状样式 tokens（序列化时忽略 null，落库 JSON 只有改过的字段）
     */
    @Data
    @JsonInclude(JsonInclude.Include.NON_NULL)
    @Schema(description = "形状样式 tokens")
    public static class ShapeTokens implements Serializable {

        @Schema(description = "填充/背景色 #rrggbb")
        private String fill;

        @Schema(description = "线条/边框色 #rrggbb")
        private String stroke;

        @Schema(description = "描边宽度（0–10）")
        private BigDecimal strokeWidth;

        @Schema(description = "圆角（0–24）")
        private Integer rx;

        @Schema(description = "文字颜色 #rrggbb")
        private String fontColor;

        @Schema(description = "文字字号（6–24）")
        private Double fontSize;

        @Schema(description = "文字字重（300/400/500/600/700）")
        private Integer fontWeight;

        @Schema(description = "文字字体（完整 CSS 字体栈，如 'Microsoft YaHei', 'PingFang SC', sans-serif）")
        private String fontFamily;

        @Schema(description = "连线外径（pt，0.2–10）：单色线线宽，也是双色线外层线宽")
        private Double outerWidth;

        @Schema(description = "连线内径（pt，0.2–10）：双色线芯线线宽，须小于外径")
        private Double innerWidth;

        @Serial
        private static final long serialVersionUID = 1L;
    }
}