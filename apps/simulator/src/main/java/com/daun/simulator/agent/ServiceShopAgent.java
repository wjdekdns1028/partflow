package com.daun.simulator.agent;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Random;

import org.springframework.stereotype.Component;

import com.daun.simulator.client.ApiResult;
import com.daun.simulator.client.PartflowDtos.UsedLot;
import com.daun.simulator.client.PartflowDtos.Vehicle;
import com.daun.simulator.config.SimProperties;
import com.daun.simulator.engine.SimContext;
import com.daun.simulator.engine.SimStats;
import com.daun.simulator.engine.SimWorld;

/**
 * 정비소(FR-SIM-14): 생산된 차마다 72~720시간 뒤 한 번 고장 여부를 굴린다. 기본 확률 0.2%, 숨은 불량 LOT이
 * 들어간 차는 15%. 고장이면 클레임을 넣고, 숨은 불량 때문이면 그 LOT 번호를 함께 보낸다.
 *
 * <p>고장 여부와 시점은 차가 나올 때 미리 정해 둔다(난수를 쓰는 순서가 생산 순서로 고정된다). 숨은 불량 LOT은
 * 입고 때 정해지므로 생산 시점에는 이미 알고 있다.
 */
@Component
public class ServiceShopAgent {

    public static final String MARK_CLAIM = "CLAIM";
    static final String RANDOM = "service-shop";

    private final SimProperties.Claim claim;
    private final SimWorld world;

    public ServiceShopAgent(SimProperties properties, SimWorld world) {
        this.claim = properties.claim();
        this.world = world;
    }

    /** 라인이 차를 한 대 만들 때마다 부른다. */
    public void onProduced(SimContext context, LocalDateTime at, Vehicle vehicle) {
        Random random = context.random(RANDOM);
        // 고장이 나든 안 나든 난수는 차마다 세 번 쓴다(확률 설정을 바꿔도 다른 차의 시점이 흔들리지 않게).
        int hours = claim.minHours() + random.nextInt(claim.maxHours() - claim.minHours() + 1);
        double roll = random.nextDouble();
        int pick = random.nextInt(Integer.MAX_VALUE);

        List<UsedLot> lots = vehicle.lots() == null ? List.of() : vehicle.lots();
        UsedLot defect = lots.stream().filter(lot -> world.defectLots().contains(lot.lotNo())).findFirst()
                .orElse(null);
        if (roll >= (defect != null ? claim.defectRate() : claim.baseRate()) || lots.isEmpty()) {
            return;
        }
        String itemCode = defect != null ? defect.itemCode() : lots.get(pick % lots.size()).itemCode();
        String lotNo = defect != null ? defect.lotNo() : null;
        context.schedule(at.plusHours(hours), "클레임 " + vehicle.vin(),
                t -> claim(context, t, vehicle.vin(), itemCode, lotNo));
    }

    private void claim(SimContext context, LocalDateTime at, String vin, String itemCode, String lotNo) {
        ApiResult<Void> result = context.api().claim(at, vin, itemCode, itemCode + " 고장", lotNo);
        if (!result.ok()) {
            context.error("클레임 " + vin, result);
            return;
        }
        context.stats().inc(SimStats.CLAIMS);
        world.mark(at, MARK_CLAIM, vin + (lotNo == null ? "" : " " + lotNo));
    }
}
