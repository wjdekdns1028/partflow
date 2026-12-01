package com.daun.partflow.production.api;

import com.daun.partflow.production.application.LineService;
import com.daun.partflow.production.application.ProductionFacade;
import com.daun.partflow.production.infra.LineStatusRepository.LineState;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class VehicleController {

    private final ProductionFacade productionFacade;
    private final LineService lineService;

    public VehicleController(ProductionFacade productionFacade, LineService lineService) {
        this.productionFacade = productionFacade;
        this.lineService = lineService;
    }

    /** 차 한 대 생산. 본문이나 specCode가 없으면 서버가 만들 수 있는 계획을 고른다. */
    @PostMapping("/api/vehicles")
    @ResponseStatus(HttpStatus.CREATED)
    public VehicleResponse produce(@RequestBody(required = false) VehicleRequest request) {
        return productionFacade.produce(request == null ? null : request.specCode());
    }

    @GetMapping("/api/line-status")
    public LineStatusResponse lineStatus() {
        LineState state = lineService.current();
        return new LineStatusResponse(state.status(), state.reason(), state.changedAt());
    }
}
