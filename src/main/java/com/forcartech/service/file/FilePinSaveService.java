package com.forcartech.service.file;

import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.forcartech.common.exception.BusinessException;
import com.forcartech.common.exception.ErrorCode;
import com.forcartech.common.util.CircuitPdfPinExtractor.PinRow;
import com.forcartech.mapper.file.CircuitNodePinFunctionMapper;
import com.forcartech.mapper.file.FileMetadataMapper;
import com.forcartech.model.entity.CircuitNodePinFunction;
import com.forcartech.model.entity.FileMetadata;
import com.forcartech.model.vo.file.FilePinSaveResultVO;
import com.forcartech.model.vo.user.LoginUserVO;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Objects;

@Service
@RequiredArgsConstructor
public class FilePinSaveService {
    private static final int BATCH_SIZE = 500;

    private final FilePinQueryService filePinQueryService;
    private final FileMetadataMapper fileMetadataMapper;
    private final CircuitNodePinFunctionMapper pinFunctionMapper;
    private final TransactionTemplate transactionTemplate;

    public FilePinSaveResultVO save(Long fileMetadataId, List<String> nodeCodes, LoginUserVO loginUser) {
        // PDF 下载和解析放在事务外，避免长时间占用数据库连接和行锁。
        var result = filePinQueryService.queryWithSource(fileMetadataId, nodeCodes, loginUser);
        FileMetadata source = result.metadata();
        if (source.getProjectId() == null || source.getVehicleModelId() == null) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR, "来源 PDF 缺少项目或车型信息");
        }
        List<CircuitNodePinFunction> records = result.rows().stream()
                .map(row -> toEntity(row, source, loginUser.getId()))
                .toList();

        return transactionTemplate.execute(transaction -> {
            // 锁定文件已有行，即使该 PDF 第一次保存，也能串行处理并发请求。
            FileMetadata locked = fileMetadataMapper.selectForUpdate(fileMetadataId);
            filePinQueryService.ensurePdfAccess(locked, loginUser);
            if (!Objects.equals(source.getStorageKey(), locked.getStorageKey())
                    || !Objects.equals(source.getProjectId(), locked.getProjectId())
                    || !Objects.equals(source.getVehicleModelId(), locked.getVehicleModelId())) {
                throw new BusinessException(ErrorCode.OPERATION_ERROR, "来源 PDF 信息已变化，请重新查询后保存");
            }
            pinFunctionMapper.deleteByFileAndNodes(fileMetadataId, result.nodeCodes());
            for (int start = 0; start < records.size(); start += BATCH_SIZE) {
                List<CircuitNodePinFunction> batch = records.subList(start,
                        Math.min(start + BATCH_SIZE, records.size()));
                if (pinFunctionMapper.insertBatch(batch) != batch.size()) {
                    throw new BusinessException(ErrorCode.OPERATION_ERROR, "保存针脚定义失败");
                }
            }
            return new FilePinSaveResultVO(result.nodeCodes().size(), records.size());
        });
    }

    private CircuitNodePinFunction toEntity(PinRow row, FileMetadata source, Long creatorId) {
        // 写库前检查字段容量，避免非严格 SQL 模式下截断针脚号或定义。
        if (row.pinNumber().length() > 50 || row.componentName().length() > 255
                || row.definition().getBytes(StandardCharsets.UTF_8).length > 65_535) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR,
                    "节点 " + row.nodeCode() + " 的针脚结果超出字段长度，请检查原理图");
        }
        CircuitNodePinFunction record = new CircuitNodePinFunction();
        record.setId(IdWorker.getId());
        record.setProjectId(source.getProjectId());
        record.setVehicleModelId(source.getVehicleModelId());
        record.setFileMetadataId(source.getId());
        record.setNodeCode(row.nodeCode());
        record.setPinNumber(row.pinNumber().isEmpty() ? null : row.pinNumber());
        record.setComponentName(row.componentName());
        record.setDefinition(row.definition().isEmpty() ? null : row.definition());
        record.setPageNumber(row.pageNumber());
        record.setStatus(row.status());
        record.setCreatorId(creatorId);
        return record;
    }
}
