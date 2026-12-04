package com.daun.partflow.trace.application;

import com.daun.partflow.common.api.PageResponse;
import com.daun.partflow.common.error.BusinessException;
import com.daun.partflow.inventory.infra.LotRepository;
import com.daun.partflow.master.domain.Item;
import com.daun.partflow.master.infra.ItemRepository;
import com.daun.partflow.production.domain.Vehicle;
import com.daun.partflow.production.infra.VehicleRepository;
import com.daun.partflow.trace.api.TraceLotResponse;
import com.daun.partflow.trace.api.TraceRangeResponse;
import com.daun.partflow.trace.api.TraceVehicleResponse;
import com.daun.partflow.trace.infra.TraceMapper;
import java.time.LocalDateTime;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** LOT 추적(FR-TRC-01·02). 근거는 생산 때 남긴 lot_consumption이다. */
@Service
@Transactional(readOnly = true)
public class TraceService {

    static final int RANGE_VIN_LIMIT = 5000;

    private final TraceMapper traceMapper;
    private final ItemRepository itemRepository;
    private final LotRepository lotRepository;
    private final VehicleRepository vehicleRepository;

    public TraceService(TraceMapper traceMapper, LotRepository lotRepository, VehicleRepository vehicleRepository,
            ItemRepository itemRepository) {
        this.itemRepository = itemRepository;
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

    /** 기간 기준(FR-KPI-02): 그 기간에 생산된 차 가운데 이 품목이 들어간 차. */
    public TraceRangeResponse vehiclesByItemBetween(String itemCode, LocalDateTime from, LocalDateTime to) {
        if (from.isAfter(to)) {
            throw BusinessException.invalidField("to", "from보다 이르면 안 됩니다");
        }
        Long itemId = itemRepository.findByItemCode(itemCode).map(Item::getId)
                .orElseThrow(() -> BusinessException.notFound("품목", itemCode));
        return new TraceRangeResponse(itemCode, from, to, traceMapper.countVehiclesByItemBetween(itemId, from, to),
                traceMapper.findVinsByItemBetween(itemId, from, to, RANGE_VIN_LIMIT));
    }

    /** 역방향: 이 차에 들어간 LOT(품목코드순, 같은 품목은 선입선출 순). */
    public List<TraceLotResponse> lotsByVehicle(String vin) {
        Vehicle vehicle = vehicleRepository.findByVin(vin).orElseThrow(() -> BusinessException.notFound("차량", vin));
        return traceMapper.findLotsByVehicle(vehicle.getId()).stream().map(TraceLotResponse::of).toList();
    }
}
