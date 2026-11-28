package com.daun.partflow.quality.domain;

import java.util.List;

/** 품질의 앱 내부 이벤트. WebSocket 방송(M6)은 여기에 붙인다. */
public final class QualityEvents {

    private QualityEvents() {
    }

    /** 불량이 등록됐다. affectedVins는 최대 200개, affectedCount는 전체 수다. */
    public record IssueOpened(String issueNo, String lotNo, String supplierCode, String source, long affectedCount,
            List<String> affectedVins) {
    }

    public record IssueClosed(String issueNo, String lotNo, String disposition, List<String> affectedVins) {
    }

    /** 같은 LOT의 클레임이 최근 168시간 안에 3건 이상이 됐다. */
    public record Suspect(String lotNo, String supplierCode, long claimCount) {
    }
}
