package com.daun.partflow.production.application;

import com.daun.partflow.common.error.BusinessException;
import com.daun.partflow.common.error.ErrorCode;
import com.daun.partflow.production.api.VehicleResponse;
import com.daun.partflow.production.domain.ProductionEvents.Missing;
import java.util.List;
import org.springframework.stereotype.Component;

/**
 * 생산 요청의 입구. 생산 트랜잭션이 부품 부족으로 롤백된 뒤에, 필요하면 별도 트랜잭션으로 라인을 세운다.
 *
 * <p>라인을 세우는 것은 specCode 없이 호출했고 열린 계획을 전부 만들 수 없을 때뿐이다(FR-PRD-03).
 * specCode를 지정한 요청이 실패한 것은 그 사양만 못 만든다는 뜻이라 라인 상태를 바꾸지 않는다.
 */
@Component
public class ProductionFacade {

    private final ProductionService productionService;
    private final LineService lineService;

    public ProductionFacade(ProductionService productionService, LineService lineService) {
        this.productionService = productionService;
        this.lineService = lineService;
    }

    public VehicleResponse produce(String specCode) {
        try {
            return productionService.produce(specCode);
        } catch (BusinessException e) {
            boolean specGiven = specCode != null && !specCode.isBlank();
            if (e.code() == ErrorCode.INSUFFICIENT_STOCK && !specGiven) {
                lineService.stop(missingOf(e));
            }
            throw e;
        }
    }

    @SuppressWarnings("unchecked")
    private static List<Missing> missingOf(BusinessException e) {
        return (List<Missing>) e.details().get("missing");
    }
}
