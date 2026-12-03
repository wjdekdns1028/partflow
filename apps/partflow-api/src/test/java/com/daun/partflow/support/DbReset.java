package com.daun.partflow.support;

import org.springframework.stereotype.Component;

import com.daun.partflow.common.application.DataResetService;

/**
 * 트랜잭션 롤백을 쓸 수 없는 테스트(시계, 배치)가 바꾼 데이터를 시드 상태로 되돌린다.
 * POST /api/admin/reset과 같은 로직(DataResetService)을 쓴다.
 */
@Component
public class DbReset {

    private final DataResetService dataResetService;

    public DbReset(DataResetService dataResetService) {
        this.dataResetService = dataResetService;
    }

    public void toSeed() {
        dataResetService.resetToSeed();
    }
}
