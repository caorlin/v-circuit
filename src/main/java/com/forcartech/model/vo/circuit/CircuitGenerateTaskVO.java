package com.forcartech.model.vo.circuit;

import lombok.Builder;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;

/**
 * @author zyj
 * @date 2026/7/31 16:35
 * @description
 */
@Data
public class CircuitGenerateTaskVO implements Serializable {
    private String taskId;
    private FileVO file;

    @Serial
    private static final long serialVersionUID = 1L;

    @Data
    @Builder
    public static class FileVO {
        private Long id;
        private Long fileMetadataId;
        private String fileName;
        private String fileType;
    }
}
