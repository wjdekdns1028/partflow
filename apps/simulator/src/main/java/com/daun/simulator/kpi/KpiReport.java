package com.daun.simulator.kpi;

import java.time.LocalDateTime;
import java.util.List;

import com.daun.simulator.config.MeasureProperties.Economics;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * 한 번의 실행 결과(FR-KPI-10). reports/{이름}-{seed}.json으로 저장한다.
 *
 * @param label       PARTFLOW, BASELINE, BASELINE-1.3 …
 * @param generatedAt 리포트를 만든 실제 날짜(yyyy-MM-dd)
 * @param commit      리포트를 만든 코드의 커밋 번호(모르면 null)
 * @param finalKpi    끝 시각의 누적 KPI
 * @param series      가상 1시간 단위 누적 KPI
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record KpiReport(String label, String mode, Double orderFactor, long seed, LocalDateTime startTime,
        LocalDateTime endTime, String generatedAt, String commit, Economics economics,
        @JsonProperty("final") KpiPoint finalKpi, List<KpiPoint> series) {
}
