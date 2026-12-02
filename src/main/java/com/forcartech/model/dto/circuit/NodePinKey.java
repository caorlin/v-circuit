package com.forcartech.model.dto.circuit;

import java.util.Locale;

/** 按完整图纸编号和物理孔位匹配，保留孔位中的前导零和连字符。 */
public record NodePinKey(String nodeCode, String pinNumber) {
    public NodePinKey {
        nodeCode = nodeCode.strip().toUpperCase(Locale.ROOT);
        pinNumber = pinNumber.strip().toUpperCase(Locale.ROOT);
    }

    @Override
    public String toString() {
        return nodeCode + " / " + pinNumber;
    }
}
