package com.daun.partflow.common.api;

import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.daun.partflow.common.application.DataResetService;
import com.daun.partflow.world.application.KpiBoard;

/**
 * 개발용 초기화 API(요구사항 7.1). 시뮬레이터가 시작하거나 다시 시작할 때 부른다.
 * 데이터를 지우는 API라 local 프로필에서만 만든다. 다른 프로필에서는 이 경로가 아예 없다(404).
 */
@RestController
@Profile("local")
public class AdminController {

    private final DataResetService dataResetService;
    private final KpiBoard kpiBoard;

    public AdminController(DataResetService dataResetService, KpiBoard kpiBoard) {
        this.kpiBoard = kpiBoard;
        this.dataResetService = dataResetService;
    }

    @PostMapping("/api/admin/reset")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void reset() {
        dataResetService.resetToSeed();
        kpiBoard.clear();
    }
}
