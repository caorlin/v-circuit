package com.forcartech.model.dto.circuit.diagram;

import com.forcartech.common.request.PageRequest;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;
import java.io.Serializable;

/**
 * @author zyj
 * @date 2026/9/4 11:12
 * @description
 */
@EqualsAndHashCode(callSuper = true)
@Data
public class PinFunctionQueryRequest extends PageRequest implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;
}
