package com.daun.partflow.world.application;

import java.util.concurrent.atomic.AtomicReference;

import org.springframework.stereotype.Component;

import com.daun.partflow.world.api.KpiRequest;

/**
 * 시뮬레이터가 마지막으로 보낸 실적(FR-KPI-12). 3D 월드가 새로고침해도 보드를 다시 그릴 수 있게 스냅샷에 담는다.
 * 업무 데이터가 아니라서 DB에 두지 않고 메모리에만 둔다. 서버를 다시 띄우면 다음 정각에 다시 채워진다.
 */
@Component
public class KpiBoard {

    private final AtomicReference<KpiRequest> last = new AtomicReference<>();

    public void update(KpiRequest kpi) {
        last.set(kpi);
    }

    /** 아직 받은 적이 없으면 null. */
    public KpiRequest last() {
        return last.get();
    }

    public void clear() {
        last.set(null);
    }
}
