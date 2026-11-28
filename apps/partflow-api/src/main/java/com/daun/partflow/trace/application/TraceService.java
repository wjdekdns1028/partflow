package com.daun.partflow.trace.application;

import com.daun.partflow.common.api.PageResponse;
import com.daun.partflow.common.error.BusinessException;
import com.daun.partflow.inventory.infra.LotRepository;
import com.daun.partflow.production.domain.Vehicle;
import com.daun.partflow.production.infra.VehicleRepository;
import com.daun.partflow.trace.api.TraceLotResponse;
import com.daun.partflow.trace.api.TraceVehicleResponse;
import com.daun.partflow.trace.infra.TraceMapper;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** LOT 추적(FR-TRC-01·02). 근거는 생산 때 남긴 lot_consumption이다. */
@Service
@Transactional(readOnly = true)
public class TraceService {

    private final TraceMapper traceMapper;
    private final LotRepository lotRepository;
    private final VehicleRepository vehicleRepository;

    public TraceService(TraceMapper traceMapper, LotRepository lotRepository, VehicleRepository vehicleRepository) {
        this.traceMapper = traceMapper;
        this.lotRepository = lotRepository;
        this.vehicleRepository = vehicleRepository;
    }

    /** 정방향: 이 LOT이 들어간 차량(생산 순)과 투입 수량. */
    public PageResponse<TraceVehicleResponse> vehiclesByLot(String lotNo, int page, int size) {
        Long lotId = lotRepository.findRefByLotNo(lotNo)
                .orElseThrow(() -> BusinessException.notFound("LOT", lotNo)).getLotId();
        int pageSize = Math.min(Math.max(size, 1), PageResponse.MAX_SIZE);
        int pageNo = Math.max(page, 0);
        long total = traceMapper.countVehiclesByLot(lotId);
        List<TraceVehicleResponse> content = traceMapper.findVehiclesByLot(lotId, (long) pageNo * pageSize, pageSize)
                .stream().map(TraceVehicleResponse::of).toList();
        return new PageResponse<>(content, pageNo, pageSize, total, (int) Math.ceil((double) total / pageSize));
    }

    /** 역방향: 이 차에 들어간 LOT(품목코드순, 같은 품목은 선입선출 순). */
    public List<TraceLotResponse> lotsByVehicle(String vin) {
        Vehicle vehicle = vehicleRepository.findByVin(vin).orElseThrow(() -> BusinessException.notFound("차량", vin));
        return traceMapper.findLotsByVehicle(vehicle.getId()).stream().map(TraceLotResponse::of).toList();
    }
}
