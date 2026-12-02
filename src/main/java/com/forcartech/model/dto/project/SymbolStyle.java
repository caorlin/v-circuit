package com.forcartech.model.dto.project;

import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.util.List;
import java.util.Map;

/**
 * @author zyj
 * @date 2026/9/21 14:50
 * @description
 */
@Data
public class SymbolStyle implements Serializable {
    private ViewBox viewBox;
    private List<Element> elements;

    @Serial
    private static final long serialVersionUID = 1L;

    @Data
    public static class ViewBox implements Serializable {
        private Integer width;
        private Integer height;

        @Serial
        private static final long serialVersionUID = 1L;
    }

    @Data
    public static class Element implements Serializable {
        private String tag;
        private Map<String, Object> attrs;

        @Serial
        private static final long serialVersionUID = 1L;
    }

}
