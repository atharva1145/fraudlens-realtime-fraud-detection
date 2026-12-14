package com.fraudlens.dataset;

import com.fraudlens.config.GlobalExceptionHandler.DomainValidationException;
import com.fraudlens.transaction.TransactionEvaluationResponse;
import java.io.IOException;
import java.util.List;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/v1")
public class DatasetController {

    private final DatasetService datasetService;

    public DatasetController(DatasetService datasetService) {
        this.datasetService = datasetService;
    }

    @PostMapping("/datasets/evaluate/builtin")
    public DatasetEvaluationResult evaluateBuiltin(
            @RequestParam(defaultValue = "PAYSIM") String datasetType,
            @RequestParam(defaultValue = "200") int maxRows) {
        return datasetService.evaluateBuiltin(datasetType, maxRows);
    }

    @PostMapping(value = "/datasets/evaluate/upload", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public DatasetEvaluationResult evaluateUpload(
            @RequestParam(defaultValue = "PAYSIM") String datasetType,
            @RequestParam(defaultValue = "500") int maxRows,
            @RequestPart("file") MultipartFile file) {
        if (file.isEmpty()) {
            throw new DomainValidationException("Uploaded CSV file is empty");
        }
        try {
            return datasetService.evaluateCsvStream(datasetType, file.getInputStream(), maxRows);
        } catch (IOException ex) {
            throw new DomainValidationException("Failed to read uploaded CSV: " + ex.getMessage());
        }
    }

    @PostMapping("/simulator/generate")
    public List<TransactionEvaluationResponse> generateSynthetic(
            @RequestParam(defaultValue = "MIXED") String scenario,
            @RequestParam(defaultValue = "8") int count) {
        return datasetService.generateSyntheticBatch(scenario, count);
    }
}
