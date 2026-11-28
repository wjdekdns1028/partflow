package com.daun.partflow.quality;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.daun.partflow.production.ProductionIntegrationTest;
import com.daun.partflow.quality.domain.QualityEvents.Suspect;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

/**
 * FR-QA-02·04. 바탕: 볼트 LOT A 40개, LOT B 100개와 다른 부품을 입고한 뒤 STD 4대를 만든다.
 * 볼트(차 1대에 60개)는 INIT 150 → A 40 → B 100 순으로 쓰인다:
 * 1호차 INIT 60, 2호차 INIT 60, 3호차 INIT 30 + A 30, 4호차 A 10 + B 50.
 * 모터(4개)는 INIT 10 → 새 LOT: 1호차 INIT 4, 2호차 INIT 4, 3호차 INIT 2 + 새 LOT 2, 4호차 새 LOT 4.
 */
class ServiceClaimApiTest extends ProductionIntegrationTest {

    String boltsA;
    String boltsB;
    String newMotors;

    @BeforeEach
    void fourCars() throws Exception {
        boltsA = stock("P-BLT", 40);
        boltsB = stock("P-BLT", 100);
        newMotors = stock("P-MTR", 10);
        stock("P-FRM", 2);
        stock("P-PNL", 4);
        plan("DA1-STD", 10, "2026-12-03T22:00:00");
        for (int i = 0; i < 4; i++) {
            produced("DA1-STD");
        }
    }

    // ---------- LOT 선택 ----------

    @Test
    void lotNo가_없고_LOT이_하나면_그_LOT으로_저장한다() throws Exception {
        claim("KDA1S000001", "P-MTR", "창문이 안 올라감", null)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.claimId").isNumber())
                .andExpect(jsonPath("$.vin").value("KDA1S000001"))
                .andExpect(jsonPath("$.itemCode").value("P-MTR"))
                .andExpect(jsonPath("$.lotNo").value("MTR-INIT-001"))
                .andExpect(jsonPath("$.symptom").value("창문이 안 올라감"))
                .andExpect(jsonPath("$.claimedAt").value("2026-12-01T06:00:00"))
                .andExpect(jsonPath("$.recentClaimCount").value(1))
                .andExpect(jsonPath("$.suspect").value(false));
    }

    @Test
    void LOT이_여러_개면_투입_수량이_가장_많은_LOT으로_저장한다() throws Exception {
        // 4호차의 볼트: LOT A 10개 + LOT B 50개 → 나중에 입고됐지만 더 많이 들어간 B
        claim("KDA1S000004", "P-BLT", "볼트 풀림", null)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.lotNo").value(boltsB));
    }

    @Test
    void 투입_수량이_같으면_먼저_입고된_LOT으로_저장한다() throws Exception {
        // 3호차의 볼트: INIT 30개 + LOT A 30개 → 먼저 입고된 INIT
        claim("KDA1S000003", "P-BLT", "볼트 풀림", null)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.lotNo").value("BLT-INIT-001"));
    }

    @Test
    void lotNo를_주면_그_차에_투입된_LOT인지_확인하고_그_LOT으로_저장한다() throws Exception {
        // 3호차의 볼트는 기본으로는 INIT이지만, 정비소가 LOT A라고 특정했다.
        claim("KDA1S000003", "P-BLT", "볼트 풀림", boltsA)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.lotNo").value(boltsA));
    }

    @Test
    void lotNo가_그_차에_투입된_LOT이_아니면_400이다() throws Exception {
        // LOT B는 4호차에만 들어갔다.
        claim("KDA1S000001", "P-BLT", "볼트 풀림", boltsB)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.details.fields.lotNo").exists());
        // 다른 품목의 LOT도 안 된다.
        claim("KDA1S000001", "P-BLT", "볼트 풀림", "MTR-INIT-001").andExpect(status().isBadRequest());

        assertThat(count("service_claim")).isZero();
    }

    @Test
    void 그_차에_투입되지_않은_품목의_클레임은_LOT_없이_저장한다() throws Exception {
        // STD 차에는 가죽 시트커버가 없다. 신고 자체는 기록으로 남긴다.
        claim("KDA1S000001", "P-LEA", "시트 찢어짐", null)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.lotNo").doesNotExist())
                .andExpect(jsonPath("$.recentClaimCount").value(0))
                .andExpect(jsonPath("$.suspect").value(false));

        assertThat(jdbc.queryForObject("SELECT lot_id FROM service_claim", Long.class)).isNull();
    }

    @Test
    void 없는_차량이나_품목이면_404이고_증상이_없으면_400이다() throws Exception {
        claim("KDA1S999999", "P-MTR", "x", null).andExpect(status().isNotFound());
        claim("KDA1S000001", "P-NONE", "x", null).andExpect(status().isNotFound());
        claim("KDA1S000001", "P-MTR", "", null)
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.details.fields.symptom").exists());
    }

    // ---------- 의심 LOT (168시간 안에 3건 이상) ----------

    @Test
    void 같은_LOT의_클레임이_3건이_되면_의심_이벤트가_나가고_의심_LOT_조회에_나온다() throws Exception {
        // 모터 INIT LOT은 1·2·3호차에 들어갔다.
        claim("KDA1S000001", "P-MTR", "창문 고장", null).andExpect(jsonPath("$.suspect").value(false));
        claim("KDA1S000002", "P-MTR", "창문 고장", null).andExpect(jsonPath("$.suspect").value(false));
        assertThat(eventCollector.of(Suspect.class)).isEmpty();
        mvc.perform(get("/api/quality/suspects")).andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(0));

        // 3건째
        claim("KDA1S000003", "P-MTR", "창문 고장", null)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.lotNo").value("MTR-INIT-001"))
                .andExpect(jsonPath("$.recentClaimCount").value(3))
                .andExpect(jsonPath("$.suspect").value(true));

        assertThat(eventCollector.of(Suspect.class)).singleElement().satisfies(event -> {
            assertThat(event.lotNo()).isEqualTo("MTR-INIT-001");
            assertThat(event.supplierCode()).isEqualTo("SUP-04");
            assertThat(event.claimCount()).isEqualTo(3);
        });
        mvc.perform(get("/api/quality/suspects"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].lotNo").value("MTR-INIT-001"))
                .andExpect(jsonPath("$[0].itemCode").value("P-MTR"))
                .andExpect(jsonPath("$[0].supplierCode").value("SUP-04"))
                .andExpect(jsonPath("$[0].claimCount").value(3))
                .andExpect(jsonPath("$[0].lastClaimedAt").value("2026-12-01T06:00:00"));
        // 자동으로 불량 등록을 하지는 않는다(담당자 판단).
        assertThat(count("quality_issue")).isZero();

        // 4건째에도 이벤트가 나간다.
        claim("KDA1S000001", "P-MTR", "또 고장", null).andExpect(jsonPath("$.suspect").value(true));
        assertThat(eventCollector.of(Suspect.class)).hasSize(2);
        assertThat(eventCollector.of(Suspect.class).get(1).claimCount()).isEqualTo(4);
    }

    @Test
    void 다른_LOT의_클레임은_따로_센다() throws Exception {
        claim("KDA1S000001", "P-MTR", "창문 고장", null);          // 모터 INIT
        claim("KDA1S000002", "P-MTR", "창문 고장", null);          // 모터 INIT
        claim("KDA1S000004", "P-MTR", "창문 고장", null)           // 모터 새 LOT
                .andExpect(jsonPath("$.lotNo").value(newMotors))
                .andExpect(jsonPath("$.recentClaimCount").value(1))
                .andExpect(jsonPath("$.suspect").value(false));

        assertThat(eventCollector.of(Suspect.class)).isEmpty();
    }

    @Test
    void 품질_이슈_이력이_있는_LOT은_의심_이벤트도_조회도_나오지_않는다() throws Exception {
        claim("KDA1S000001", "P-MTR", "창문 고장", null);
        claim("KDA1S000002", "P-MTR", "창문 고장", null);
        claim("KDA1S000003", "P-MTR", "창문 고장", null).andExpect(jsonPath("$.suspect").value(true));

        // 담당자가 불량을 등록했다.
        mvc.perform(post("/api/quality-issues").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"lotNo\":\"MTR-INIT-001\",\"source\":\"SERVICE_CLAIM\",\"description\":\"클레임 3건\"}"))
                .andExpect(status().isCreated());

        mvc.perform(get("/api/quality/suspects")).andExpect(jsonPath("$.length()").value(0));
        claim("KDA1S000001", "P-MTR", "또 고장", null)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.recentClaimCount").value(4))
                .andExpect(jsonPath("$.suspect").value(false));
        assertThat(eventCollector.of(Suspect.class)).hasSize(1);

        // 이슈를 RELEASE로 닫아도 이력이 있으므로 다시 의심 LOT이 되지 않는다.
        mvc.perform(post("/api/quality-issues/QI-261201-001/close").contentType(MediaType.APPLICATION_JSON)
                .content("{\"disposition\":\"RELEASE\"}")).andExpect(status().isOk());
        mvc.perform(get("/api/quality/suspects")).andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    void 클레임은_최근_168시간_것만_센다() throws Exception {
        claimAt("2026-12-01T06:00:00", "KDA1S000001");
        claimAt("2026-12-05T06:00:00", "KDA1S000002");
        // 첫 클레임에서 169시간 뒤: 첫 클레임은 창 밖이다 → 2건
        claimAt("2026-12-08T07:00:00", "KDA1S000003")
                .andExpect(jsonPath("$.recentClaimCount").value(2))
                .andExpect(jsonPath("$.suspect").value(false));
        assertThat(eventCollector.of(Suspect.class)).isEmpty();
        mvc.perform(get("/api/quality/suspects")).andExpect(jsonPath("$.length()").value(0));

        // 같은 시각에 한 건 더: 창 안에 3건
        claimAt("2026-12-08T07:00:00", "KDA1S000001")
                .andExpect(jsonPath("$.recentClaimCount").value(3))
                .andExpect(jsonPath("$.suspect").value(true));
        mvc.perform(get("/api/quality/suspects"))
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].claimCount").value(3))
                .andExpect(jsonPath("$[0].lastClaimedAt").value("2026-12-08T07:00:00"));
    }

    @Test
    void 정확히_168시간_전의_클레임은_창_안이다() throws Exception {
        claimAt("2026-12-01T06:00:00", "KDA1S000001");
        claimAt("2026-12-05T06:00:00", "KDA1S000002");
        claimAt("2026-12-08T06:00:00", "KDA1S000003")   // 첫 클레임에서 정확히 168시간 뒤
                .andExpect(jsonPath("$.recentClaimCount").value(3))
                .andExpect(jsonPath("$.suspect").value(true));
    }

    // ---------- 도우미 ----------

    private ResultActions claim(String vin, String itemCode, String symptom, String lotNo) throws Exception {
        String lot = lotNo == null ? "" : ",\"lotNo\":\"" + lotNo + "\"";
        return mvc.perform(post("/api/service-claims").contentType(MediaType.APPLICATION_JSON)
                .content("{\"vin\":\"%s\",\"itemCode\":\"%s\",\"symptom\":\"%s\"%s}".formatted(vin, itemCode, symptom, lot)));
    }

    /** X-Sim-Time 헤더로 업무 시각을 옮기며 모터 클레임을 등록한다. */
    private ResultActions claimAt(String simTime, String vin) throws Exception {
        return mvc.perform(post("/api/service-claims").header("X-Sim-Time", simTime)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"vin\":\"%s\",\"itemCode\":\"P-MTR\",\"symptom\":\"창문 고장\"}".formatted(vin)));
    }
}
