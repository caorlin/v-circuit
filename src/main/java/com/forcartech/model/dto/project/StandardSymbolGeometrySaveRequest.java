package com.forcartech.model.dto.project;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;

/**
 * 保存符号几何请求（前端已把 SVG 解析成几何，此处原样落库，不走 AI）
 *
 * @author zyj
 * @date 2026/9/28
 */
@Data
@Schema(description = "保存符号几何请求")
public class StandardSymbolGeometrySaveRequest implements Serializable {

    @Schema(description = "符号登记键：circuit-component/circuit-power-box/circuit-component-incomplete/"
            + "circuit-ground/circuit-terminal/circuit-twisted/circuit-relay/fuse",
            requiredMode = Schema.RequiredMode.REQUIRED)
    private String symbolKey;

    /**
     * 与前端 {@code SymbolGeometry} 同构；放开为 Object 是为了白名单只维护一份
     * （{@code SymbolGeometryValidator}），不在 DTO 里另建强类型嵌套类 —— 否则白名单
     * 变化要改两处 Java，反而更易漂移。也接受同构 JSON 串。
     */
    @Schema(description = "几何：viewBox + 图元清单（也接受同构 JSON 串）",
            requiredMode = Schema.RequiredMode.REQUIRED)
    private Object geometry;

    @Schema(description = "来源：svg-import / ai / manual，仅审计用")
    private String source;

    @Serial
    private static final long serialVersionUID = 1L;
}
