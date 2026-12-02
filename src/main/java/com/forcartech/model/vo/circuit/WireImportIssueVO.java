package com.forcartech.model.vo.circuit;

import com.forcartech.model.enums.WireImportIssueEnum;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.util.List;

/**
 * @author zyj
 */
@Data
@Builder
@Schema(description = "导入校验问题明细")
public class WireImportIssueVO implements Serializable {
    @Schema(description = "Excel 行号（1=表头，数据从 2 开始）", example = "7")
    private Integer rowNo;

    @Schema(description = "该行「序号」列的值，便于用户在 Excel 里定位", example = "6")
    private Integer number;

    @Schema(description = "问题列：线号 / From / 孔位1(From) / To / 孔位2(To)", example = "线号")
    private String column;

    @Schema(description = "问题码", example = "WIRE_NO_DUPLICATED")
    private WireImportIssueEnum code;

    @Schema(description = "可直接展示的中文描述")
    private String message;

    @Schema(description = "触发问题的原值", example = "ACN23F")
    private String value;

    @Schema(description = "同一问题涉及的行号（重复/翻转类带同组全部行）")
    private List<Integer> relatedRows;

    @Serial
    private static final long serialVersionUID = 1L;
}
