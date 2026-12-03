package com.daun.partflow.common.application;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 업무 데이터를 시드 상태로 되돌린다(요구사항 3.3). POST /api/admin/reset(local 프로필)과 통합 테스트가 쓴다.
 *
 * <p>마스터(품목, BOM, 협력사, 사양)는 건드리지 않는다. INIT LOT은 지금 시드의 수량(received_qty)으로 돌아가므로,
 * 로컬 시드(48대분)를 쓰는 환경에서는 48대분으로 복원된다.
 */
@Service
public class DataResetService {

    private final JdbcTemplate jdbc;

    public DataResetService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Transactional
    public void resetToSeed() {
        // 연계
        jdbc.update("DELETE FROM interface_log");
        jdbc.update("DELETE FROM interface_outbox");
        // 생산·품질·통보 기록을 지우고 라인과 협력사 상태를 시드 값으로 되돌린다.
        jdbc.update("DELETE FROM service_claim");
        jdbc.update("DELETE FROM quality_issue");
        jdbc.update("DELETE FROM supplier_notice");
        jdbc.update("DELETE FROM lot_consumption");
        jdbc.update("DELETE FROM vehicle");
        jdbc.update("UPDATE line_status SET status = 'RUNNING', reason = NULL, changed_at = '2026-12-01 06:00:00' WHERE id = 1");
        jdbc.update("UPDATE supplier SET status = 'ACTIVE'");
        // 입고·납품·발주와 그로 생긴 LOT·재고 이력을 지우고, 재고를 시드(INIT LOT) 값으로 되돌린다.
        jdbc.update("DELETE FROM goods_receipt");
        jdbc.update("DELETE FROM delivery");
        jdbc.update("DELETE FROM inventory_tx WHERE ref_type <> 'INIT'");
        jdbc.update("DELETE FROM lot WHERE lot_no NOT LIKE '%-INIT-001'");
        jdbc.update("UPDATE lot SET remaining_qty = received_qty, status = 'AVAILABLE'");
        jdbc.update("UPDATE inventory inv JOIN lot l ON l.item_id = inv.item_id SET inv.on_hand_qty = l.received_qty");
        jdbc.update("DELETE FROM purchase_order");
        jdbc.update("DELETE FROM mrp_result");
        jdbc.update("DELETE FROM mrp_run");
        jdbc.update("DELETE FROM production_plan");
        // 채번과 업무 시계
        jdbc.update("DELETE FROM number_sequence");
        jdbc.update("""
                UPDATE business_clock
                SET sim_time = '2026-12-01 06:00:00', speed = 0, last_clock_at = '2026-12-01 06:00:00'
                WHERE id = 1
                """);
    }
}
