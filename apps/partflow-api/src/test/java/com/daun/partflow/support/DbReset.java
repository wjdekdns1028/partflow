package com.daun.partflow.support;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * 트랜잭션 롤백을 쓸 수 없는 테스트(시계, 배치)가 바꾼 데이터를 시드 상태로 되돌린다.
 * /api/admin/reset(M7)이 생기면 그쪽 로직을 쓰도록 바꾼다.
 */
@Component
public class DbReset {

    private final JdbcTemplate jdbc;

    public DbReset(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public void toSeed() {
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
        jdbc.update("DELETE FROM number_sequence");
        jdbc.update("""
                UPDATE business_clock
                SET sim_time = '2026-12-01 06:00:00', speed = 0, last_clock_at = '2026-12-01 06:00:00'
                WHERE id = 1
                """);
    }
}
