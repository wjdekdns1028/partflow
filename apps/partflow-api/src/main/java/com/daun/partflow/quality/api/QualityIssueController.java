package com.daun.partflow.quality.api;

import com.daun.partflow.common.api.PageResponse;
import com.daun.partflow.quality.application.QualityIssueService;
import com.daun.partflow.quality.domain.IssueStatus;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class QualityIssueController {

    private final QualityIssueService qualityIssueService;

    public QualityIssueController(QualityIssueService qualityIssueService) {
        this.qualityIssueService = qualityIssueService;
    }

    @PostMapping("/api/quality-issues")
    @ResponseStatus(HttpStatus.CREATED)
    public QualityIssueResponse register(@Valid @RequestBody QualityIssueRequest request) {
        return qualityIssueService.register(request);
    }

    @GetMapping("/api/quality-issues")
    public PageResponse<QualityIssueResponse> list(@RequestParam(required = false) IssueStatus status,
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
        return qualityIssueService.list(status, page, size);
    }

    @PostMapping("/api/quality-issues/{issueNo}/close")
    public QualityIssueResponse close(@PathVariable String issueNo,
            @Valid @RequestBody QualityIssueCloseRequest request) {
        return qualityIssueService.close(issueNo, request.disposition());
    }

    /** 리콜 대상 차량. 차량당 한 행이다. */
    @GetMapping("/api/recalls")
    public PageResponse<RecallResponse> recalls(@RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return qualityIssueService.recalls(page, size);
    }
}
