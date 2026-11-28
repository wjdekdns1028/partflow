package com.daun.partflow.mrp;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.daun.partflow.mrp.domain.AggregatedRequirement;
import com.daun.partflow.mrp.domain.GrossRequirement;
import com.daun.partflow.mrp.domain.ItemPlanningData;
import com.daun.partflow.mrp.domain.MrpCalculator;
import com.daun.partflow.mrp.domain.MrpLine;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

/**
 * FR-MRP-03 계산 규칙과 요구사항 9.2 골든 표.
 *
 * <p>골든 조건: 3.3 시드, 열린 발주 없음, 기준 시각 2026-12-01T06:00,
 * 생산계획 DA1-STD 10대·DA1-PRM 5대(둘 다 납기 2026-12-03T22:00).
 */
class MrpCalculatorTest {

    // 품목 id (시드와 같은 순서)
    static final long P_FRM = 4, P_FAB = 5, P_LEA = 6, P_PNL = 7, P_MTR = 8, P_TIR = 9, P_BLT = 10;

    static final LocalDateTime BASE = LocalDateTime.of(2026, 12, 1, 6, 0);
    static final LocalDateTime DUE = LocalDateTime.of(2026, 12, 3, 22, 0);
    static final LocalDateTime NEED_BY = LocalDateTime.of(2026, 12, 2, 22, 0);

    /** 3.3 시드의 품목 정보와 초기재고. 입고예정은 0. (id, LLC, 리드타임, 안전재고, 발주단위, 현재고, 입고예정) */
    static Map<Long, ItemPlanningData> seedItems() {
        return index(
                new ItemPlanningData(P_FRM, 2, 12, 5, 1, 6, 0),
                new ItemPlanningData(P_FAB, 2, 10, 4, 1, 40, 0),
                new ItemPlanningData(P_LEA, 2, 10, 2, 1, 2, 0),
                new ItemPlanningData(P_PNL, 2, 14, 8, 1, 12, 0),
                new ItemPlanningData(P_MTR, 2, 16, 8, 1, 10, 0),
                new ItemPlanningData(P_TIR, 1, 10, 8, 4, 20, 0),
                new ItemPlanningData(P_BLT, 2, 6, 50, 100, 150, 0));
    }

    /**
     * 골든 계획을 BOM으로 펼친 결과. 배치의 Step 1이 만드는 것과 같은 모양으로,
     * 계획마다·BOM 경로마다 한 줄이다(차 1대분: 타이어 4, 볼트 20+16+24, 시트커버 2, 프레임 2, 패널 4, 모터 4).
     */
    static List<GrossRequirement> goldenRequirements() {
        List<GrossRequirement> reqs = new ArrayList<>();
        int std = 10, prm = 5;
        for (int cars : new int[] {std, prm}) {
            reqs.add(new GrossRequirement(P_TIR, cars * 4, DUE));
            reqs.add(new GrossRequirement(P_BLT, cars * 20, DUE));   // 차체에 직접
            reqs.add(new GrossRequirement(P_BLT, cars * 16, DUE));   // 시트 2개 × 8
            reqs.add(new GrossRequirement(P_BLT, cars * 24, DUE));   // 도어 4개 × 6
            reqs.add(new GrossRequirement(P_FRM, cars * 2, DUE));
            reqs.add(new GrossRequirement(P_PNL, cars * 4, DUE));
            reqs.add(new GrossRequirement(P_MTR, cars * 4, DUE));
        }
        reqs.add(new GrossRequirement(P_FAB, std * 2, DUE));         // STD만 직물
        reqs.add(new GrossRequirement(P_LEA, prm * 2, DUE));         // PRM만 가죽
        return reqs;
    }

    @Nested
    class 골든_표_9_2 {

        @Test
        void 첫_실행_결과가_표의_숫자와_정확히_같다() {
            List<MrpLine> lines = MrpCalculator.calculate(BASE, goldenRequirements(), seedItems());

            //                          품목   LLC 총소요 현재고 입고예정 안전재고 순소요 발주량 need_by  order_by                 late
            assertThat(lines).containsExactlyInAnyOrder(
                    new MrpLine(P_TIR, 1, 60, 20, 0, 8, 48, 48, NEED_BY, at(2, 12), false),
                    new MrpLine(P_BLT, 2, 900, 150, 0, 50, 800, 800, NEED_BY, at(2, 16), false),
                    new MrpLine(P_FAB, 2, 20, 40, 0, 4, 0, 0, NEED_BY, null, false),
                    new MrpLine(P_FRM, 2, 30, 6, 0, 5, 29, 29, NEED_BY, at(2, 10), false),
                    new MrpLine(P_LEA, 2, 10, 2, 0, 2, 10, 10, NEED_BY, at(2, 12), false),
                    new MrpLine(P_MTR, 2, 60, 10, 0, 8, 58, 58, NEED_BY, at(2, 6), false),
                    new MrpLine(P_PNL, 2, 60, 12, 0, 8, 56, 56, NEED_BY, at(2, 8), false));
        }

        @Test
        void 자동_발주가_입고예정으로_잡히면_발주량이_전부_0이다() {
            // 첫 실행의 발주량이 그대로 입고예정이 된 상태로 다시 계산한다.
            Map<Long, MrpLine> first = byItem(MrpCalculator.calculate(BASE, goldenRequirements(), seedItems()));
            Map<Long, ItemPlanningData> afterRelease = new HashMap<>();
            seedItems().forEach((id, item) -> afterRelease.put(id, new ItemPlanningData(id, item.lowLevelCode(),
                    item.leadTimeHours(), item.safetyStock(), item.lotSize(), item.onHand(),
                    first.get(id).plannedQty())));

            List<MrpLine> second = MrpCalculator.calculate(BASE, goldenRequirements(), afterRelease);

            assertThat(second).hasSize(7);
            assertThat(second).allSatisfy(line -> {
                assertThat(line.netReq()).isZero();
                assertThat(line.plannedQty()).isZero();
                assertThat(line.orderBy()).isNull();
                assertThat(line.late()).isFalse();
            });
            assertThat(byItem(second).get(P_BLT).scheduledReceipt()).isEqualTo(800);
        }

        @Test
        void 기준_시각이_12월_2일_9시면_모터와_패널의_order_by가_기준_시각이_되고_late다() {
            LocalDateTime base = at(2, 9);

            Map<Long, MrpLine> lines = byItem(MrpCalculator.calculate(base, goldenRequirements(), seedItems()));

            // 원래 order_by: 모터 06:00, 패널 08:00 → 이미 지났다.
            assertThat(lines.get(P_MTR).orderBy()).isEqualTo(base);
            assertThat(lines.get(P_MTR).late()).isTrue();
            assertThat(lines.get(P_PNL).orderBy()).isEqualTo(base);
            assertThat(lines.get(P_PNL).late()).isTrue();
            // 나머지는 아직 여유가 있다.
            assertThat(lines.get(P_FRM).orderBy()).isEqualTo(at(2, 10));
            assertThat(lines.get(P_FRM).late()).isFalse();
            assertThat(lines.get(P_TIR).late()).isFalse();
            assertThat(lines.get(P_LEA).late()).isFalse();
            assertThat(lines.get(P_BLT).late()).isFalse();
            assertThat(lines.get(P_FAB).late()).isFalse();
            // 수량은 기준 시각과 관계없이 같다.
            assertThat(lines.get(P_MTR).plannedQty()).isEqualTo(58);
            assertThat(lines.get(P_PNL).plannedQty()).isEqualTo(56);
        }

        @Test
        void 결과는_LLC_오름차순으로_나온다() {
            List<MrpLine> lines = MrpCalculator.calculate(BASE, goldenRequirements(), seedItems());

            assertThat(lines.get(0).itemId()).isEqualTo(P_TIR);   // LLC 1은 타이어뿐
            assertThat(lines).extracting(MrpLine::lowLevelCode).isSorted();
        }
    }

    @Nested
    class 총소요_집계 {

        @Test
        void 품목별로_모든_계획과_경로의_수량을_더한다() {
            Map<Long, AggregatedRequirement> agg = MrpCalculator.aggregate(goldenRequirements()).stream()
                    .collect(Collectors.toMap(AggregatedRequirement::itemId, Function.identity()));

            assertThat(agg).hasSize(7);
            assertThat(agg.get(P_TIR).grossReq()).isEqualTo(60);
            assertThat(agg.get(P_BLT).grossReq()).isEqualTo(900);
            assertThat(agg.get(P_FAB).grossReq()).isEqualTo(20);
            assertThat(agg.get(P_FRM).grossReq()).isEqualTo(30);
            assertThat(agg.get(P_LEA).grossReq()).isEqualTo(10);
            assertThat(agg.get(P_MTR).grossReq()).isEqualTo(60);
            assertThat(agg.get(P_PNL).grossReq()).isEqualTo(60);
        }

        @Test
        void need_by는_그_품목을_쓰는_계획_중_가장_이른_납기에서_24시간을_뺀_시각이다() {
            List<GrossRequirement> reqs = List.of(
                    new GrossRequirement(P_FAB, 20, at(5, 22)),    // 직물은 늦은 계획만 쓴다
                    new GrossRequirement(P_FRM, 20, at(5, 22)),
                    new GrossRequirement(P_FRM, 10, at(3, 22)));   // 프레임은 이른 계획도 쓴다

            Map<Long, AggregatedRequirement> agg = MrpCalculator.aggregate(reqs).stream()
                    .collect(Collectors.toMap(AggregatedRequirement::itemId, Function.identity()));

            assertThat(agg.get(P_FAB).needBy()).isEqualTo(at(4, 22));
            assertThat(agg.get(P_FRM).needBy()).isEqualTo(at(2, 22));
            assertThat(agg.get(P_FRM).grossReq()).isEqualTo(30);
        }

        @Test
        void 소요가_없으면_결과도_없다() {
            assertThat(MrpCalculator.aggregate(List.of())).isEmpty();
            assertThat(MrpCalculator.calculate(BASE, List.of(), seedItems())).isEmpty();
        }
    }

    @Nested
    class 네팅 {

        // 리드타임 10시간, 안전재고 8, 발주단위 4, 현재고 20 (타이어)
        final ItemPlanningData tire = new ItemPlanningData(P_TIR, 1, 10, 8, 4, 20, 0);

        @Test
        void 순소요는_총소요_더하기_안전재고_빼기_현재고_빼기_입고예정이다() {
            MrpLine line = MrpCalculator.net(BASE, withScheduled(tire, 12), 60, NEED_BY);

            assertThat(line.netReq()).isEqualTo(60 + 8 - 20 - 12);
            assertThat(line.plannedQty()).isEqualTo(36);
        }

        @Test
        void 순소요는_음수가_되지_않는다() {
            MrpLine line = MrpCalculator.net(BASE, tire, 5, NEED_BY);

            assertThat(line.netReq()).isZero();
            assertThat(line.plannedQty()).isZero();
            assertThat(line.orderBy()).isNull();
            assertThat(line.needBy()).isEqualTo(NEED_BY);
        }

        @Test
        void 발주량은_발주단위로_올림한다() {
            // 순소요 46 → 4개 단위 48
            assertThat(MrpCalculator.net(BASE, tire, 58, NEED_BY).netReq()).isEqualTo(46);
            assertThat(MrpCalculator.net(BASE, tire, 58, NEED_BY).plannedQty()).isEqualTo(48);

            // 볼트: 순소요 801 → 100개 단위 900, 순소요 800 → 그대로 800
            ItemPlanningData bolt = new ItemPlanningData(P_BLT, 2, 6, 50, 100, 150, 0);
            assertThat(MrpCalculator.net(BASE, bolt, 901, NEED_BY).plannedQty()).isEqualTo(900);
            assertThat(MrpCalculator.net(BASE, bolt, 900, NEED_BY).plannedQty()).isEqualTo(800);
        }

        @Test
        void order_by는_need_by에서_리드타임을_뺀_시각이다() {
            MrpLine line = MrpCalculator.net(BASE, tire, 60, NEED_BY);

            assertThat(line.orderBy()).isEqualTo(NEED_BY.minusHours(10));
            assertThat(line.late()).isFalse();
        }

        @Test
        void order_by가_기준_시각보다_이르면_기준_시각으로_바꾸고_late다() {
            LocalDateTime base = NEED_BY.minusHours(3);   // 리드타임 10시간인데 3시간밖에 안 남음

            MrpLine line = MrpCalculator.net(base, tire, 60, NEED_BY);

            assertThat(line.orderBy()).isEqualTo(base);
            assertThat(line.late()).isTrue();
        }

        @Test
        void order_by가_기준_시각과_같으면_late가_아니다() {
            LocalDateTime base = NEED_BY.minusHours(10);

            MrpLine line = MrpCalculator.net(base, tire, 60, NEED_BY);

            assertThat(line.orderBy()).isEqualTo(base);
            assertThat(line.late()).isFalse();
        }

        @Test
        void 살_것이_없으면_시간이_지났어도_late가_아니다() {
            LocalDateTime base = NEED_BY.plusHours(5);

            MrpLine line = MrpCalculator.net(base, tire, 5, NEED_BY);

            assertThat(line.plannedQty()).isZero();
            assertThat(line.late()).isFalse();
        }
    }

    @Test
    void 품목_정보가_없는_소요가_있으면_예외다() {
        assertThatThrownBy(() -> MrpCalculator.calculate(BASE,
                List.of(new GrossRequirement(999L, 10, DUE)), seedItems()))
                .isInstanceOf(IllegalArgumentException.class);
    }

    // ---------- 도우미 ----------

    /** 2026년 12월 day일 hour시 */
    private static LocalDateTime at(int day, int hour) {
        return LocalDateTime.of(2026, 12, day, hour, 0);
    }

    private static Map<Long, ItemPlanningData> index(ItemPlanningData... items) {
        Map<Long, ItemPlanningData> map = new HashMap<>();
        for (ItemPlanningData item : items) {
            map.put(item.itemId(), item);
        }
        return map;
    }

    private static Map<Long, MrpLine> byItem(List<MrpLine> lines) {
        return lines.stream().collect(Collectors.toMap(MrpLine::itemId, Function.identity()));
    }

    private static ItemPlanningData withScheduled(ItemPlanningData item, int scheduledReceipt) {
        return new ItemPlanningData(item.itemId(), item.lowLevelCode(), item.leadTimeHours(), item.safetyStock(),
                item.lotSize(), item.onHand(), scheduledReceipt);
    }
}
