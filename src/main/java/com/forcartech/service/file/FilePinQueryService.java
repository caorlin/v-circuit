package com.forcartech.service.file;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.forcartech.common.constant.RoleConstant;
import com.forcartech.common.exception.BusinessException;
import com.forcartech.common.exception.ErrorCode;
import com.forcartech.common.manager.MinioManager;
import com.forcartech.common.util.CircuitPdfPinExtractor;
import com.forcartech.common.util.CircuitPdfPinExtractor.NoTextLayerException;
import com.forcartech.common.util.CircuitPdfPinExtractor.PinRow;
import com.forcartech.mapper.file.FileMetadataMapper;
import com.forcartech.mapper.system.UserProjectMapper;
import com.forcartech.model.entity.FileMetadata;
import com.forcartech.model.entity.UserProject;
import com.forcartech.model.vo.user.LoginUserVO;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.pdfbox.pdmodel.encryption.InvalidPasswordException;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

@Service
@RequiredArgsConstructor
@Slf4j
public class FilePinQueryService {
    private final FileMetadataMapper fileMetadataMapper;
    private final UserProjectMapper userProjectMapper;
    private final MinioManager minioManager;

    public List<PinRow> query(Long fileMetadataId, List<String> nodeCodes, LoginUserVO loginUser) {
        return queryWithSource(fileMetadataId, nodeCodes, loginUser).rows();
    }

    /** 保存流程同时使用解析结果及其来源快照，校验解析期间文件归属是否发生变化。 */
    PinQueryResult queryWithSource(Long fileMetadataId, List<String> nodeCodes, LoginUserVO loginUser) {
        if (loginUser == null || loginUser.getId() == null) {
            throw new BusinessException(ErrorCode.NOT_LOGIN_ERROR);
        }
        if (fileMetadataId == null || fileMetadataId <= 0) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR, "文件元数据 ID 无效");
        }
        List<String> codes = nodeCodes == null ? List.of() : nodeCodes.stream()
                .filter(Objects::nonNull)
                .map(code -> code.strip().toUpperCase(Locale.ROOT))
                .filter(code -> !code.isEmpty())
                .distinct()
                .toList();
        if (codes.isEmpty()) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR, "请输入至少一个图纸编号");
        }
        if (codes.stream().anyMatch(code -> code.length() > 100)) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR, "图纸编号长度不能超过 100 个字符");
        }

        FileMetadata metadata = fileMetadataMapper.selectById(fileMetadataId);
        ensurePdfAccess(metadata, loginUser);
        return new PinQueryResult(metadata, codes, readPins(metadata, codes));
    }

    record PinQueryResult(FileMetadata metadata, List<String> nodeCodes, List<PinRow> rows) {
    }

    void ensurePdfAccess(FileMetadata metadata, LoginUserVO loginUser) {
        if (metadata == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND_ERROR, "文件不存在");
        }
        // 以数据库中记录的项目归属校验权限，再凭存储键读取原始 PDF。
        ensureProjectAccess(metadata.getProjectId(), loginUser);
        if (!MediaType.APPLICATION_PDF_VALUE.equalsIgnoreCase(metadata.getMimeType())) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR, "请选择上传的原理图 PDF");
        }
        if (metadata.getStorageKey() == null || metadata.getStorageKey().isBlank()) {
            throw new BusinessException(ErrorCode.OPERATION_ERROR, "PDF 文件尚未准备好");
        }
    }

    private void ensureProjectAccess(Long projectId, LoginUserVO loginUser) {
        if (RoleConstant.ROLE_SYSTEM_ADMIN.equals(loginUser.getRoleCode())) {
            return;
        }
        if (projectId == null || !userProjectMapper.exists(new LambdaQueryWrapper<UserProject>()
                .eq(UserProject::getUserId, loginUser.getId())
                .eq(UserProject::getProjectId, projectId))) {
            throw new BusinessException(ErrorCode.FORBIDDEN_ERROR, "无权访问此项目的文件");
        }
    }

    private List<PinRow> readPins(FileMetadata metadata, List<String> nodeCodes) {
        Path temporaryPdf = null;
        try {
            // 将对象存储的输入流落到临时文件，供 PDFBox 随机读取。
            temporaryPdf = Files.createTempFile("circuit-pin-", ".pdf");
            try (InputStream input = minioManager.getFile(metadata.getStorageKey());
                 OutputStream output = Files.newOutputStream(temporaryPdf)) {
                input.transferTo(output);
            }
            return CircuitPdfPinExtractor.extract(temporaryPdf, nodeCodes);
        } catch (NoTextLayerException e) {
            throw new BusinessException(ErrorCode.OPERATION_ERROR, "PDF 没有可读取的文字层，请上传带文字层的原理图 PDF");
        } catch (InvalidPasswordException e) {
            throw new BusinessException(ErrorCode.OPERATION_ERROR, "PDF 需要密码，请上传解密后的原理图 PDF");
        } catch (Exception e) {
            log.error("读取或解析原理图 PDF 失败,fileMetadataId={}", metadata.getId(), e);
            throw new BusinessException(ErrorCode.OPERATION_ERROR, "读取或解析原理图 PDF 失败");
        } finally {
            if (temporaryPdf != null) {
                try {
                    Files.deleteIfExists(temporaryPdf);
                } catch (IOException e) {
                    log.warn("清理原理图 PDF 临时文件失败,fileMetadataId={}", metadata.getId(), e);
                }
            }
        }
    }
}
