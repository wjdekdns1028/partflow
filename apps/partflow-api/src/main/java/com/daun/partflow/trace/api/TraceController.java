package com.daun.partflow.trace.api;

import com.daun.partflow.common.api.PageResponse;
import com.daun.partflow.trace.application.TraceService;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/trace")
public class TraceController {

    private final TraceService traceService;

    public TraceController(TraceService traceService) {
        this.traceService = traceService;
    }

    /** 정방향 추적: 이 LOT이 들어간 차량. */
    @GetMapping("/lots/{lotNo}/vehicles")
    public PageResponse<TraceVehicleResponse> vehiclesByLot(@PathVariable String lotNo,
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
        return traceService.vehiclesByLot(lotNo, page, size);
    }

    /** 역방향 추적: 이 차에 들어간 LOT. */
    @GetMapping("/vehicles/{vin}/lots")
    public List<TraceLotResponse> lotsByVehicle(@PathVariable String vin) {
        return traceService.lotsByVehicle(vin);
    }
}
