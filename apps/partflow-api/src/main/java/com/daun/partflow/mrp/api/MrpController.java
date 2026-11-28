package com.daun.partflow.mrp.api;

import com.daun.partflow.common.api.PageResponse;
import com.daun.partflow.mrp.application.MrpRunService;
import com.daun.partflow.mrp.domain.MrpRun;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/mrp/runs")
public class MrpController {

    private final MrpRunService mrpRunService;

    public MrpController(MrpRunService mrpRunService) {
        this.mrpRunService = mrpRunService;
    }

    /**
     * MRP 수동 실행(동기). 본문이 없거나 runNo가 없으면 새 실행, runNo가 있으면 그 FAILED 실행을 재시작한다.
     * 계산이 실패해도 201이고 status가 FAILED다.
     */
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public MrpRunResponse run(@RequestBody(required = false) MrpRunRequest request) {
        boolean restart = request != null && request.runNo() != null && !request.runNo().isBlank();
        MrpRun run = restart ? mrpRunService.restart(request.runNo()) : mrpRunService.runNow();
        return MrpRunResponse.of(run);
    }

    @GetMapping
    public PageResponse<MrpRunResponse> runs(@RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return mrpRunService.runs(page, size);
    }

    @GetMapping("/{runNo}/results")
    public PageResponse<MrpResultResponse> results(@PathVariable String runNo,
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
        return mrpRunService.results(runNo, page, size);
    }
}
