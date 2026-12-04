package com.daun.datagen;

import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.springframework.jdbc.core.JdbcTemplate;

/**
 * 성능 측정용 데이터를 만든다. 모두 JDBC batch insert다. 만든 것은 코드에 G가 붙어 시드 데이터와 구분된다
 * (품목 V-G…/A-G…/P-G…, 사양 SPEC-G…, 계획 PP-GEN-…, 차 KGEN…, LOT GEN-…).
 * 재고 규칙(inventory.on_hand_qty = AVAILABLE LOT 잔량 합)은 여기서도 지킨다.
 */
public class Generator {

    private static final int BATCH = 5_000;
    private static final int FANOUT = 2;
    /** 업무 시계의 시드 시각. */
    private static final LocalDateTime CLOCK = LocalDateTime.parse("2026-12-01T06:00:00");
    /** DA1-STD 한 대에 들어가는 부품 수(시드 BOM의 정전개 결과). */
    static final Map<String, Integer> PER_CAR = Map.of(
            "P-TIR", 4, "P-BLT", 60, "P-FRM", 2, "P-FAB", 2, "P-PNL", 4, "P-MTR", 4);
    /** LOT 사용 이력에 쓰는 품목(차 1대에 8행: 여섯 품목 + 볼트·타이어를 한 번 더). */
    private static final List<String> TRACE_ITEMS =
            List.of("P-TIR", "P-BLT", "P-FRM", "P-FAB", "P-PNL", "P-MTR", "P-BLT", "P-TIR");

    private final JdbcTemplate jdbc;

    public Generator(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** 한 제품 트리의 품목 수: 깊이 d, 가지 2개면 2^(d+1) − 1. */
    static int itemsPerTree(int depth) {
        return (1 << (depth + 1)) - 1;
    }

    /**
     * 제품 트리를 만든다. 트리 하나는 완성품 1개 아래로 깊이 depth까지 가지가 2개씩 뻗는다. 맨 아래 품목은
     * BUY(재고 행, 단가, 기본 협력사 있음), 나머지는 MAKE다. 완성품마다 사양을 하나 만든다.
     *
     * @return 만든 트리 수
     */
    public int products(int items, int depth) {
        if (depth < 1 || depth > 10) {
            throw new IllegalArgumentException("--depth는 1~10이어야 합니다: " + depth);
        }
        long started = System.nanoTime();
        int perTree = itemsPerTree(depth);
        int trees = Math.max(1, items / perTree);
        List<Long> suppliers = jdbc.queryForList("SELECT id FROM supplier ORDER BY id", Long.class);
        int offset = count("SELECT COUNT(*) FROM item WHERE item_code LIKE 'V-G%'");

        // 품목: 트리 t의 n번째(1부터, 힙 번호) 품목. 부모는 n/2, 레벨은 floor(log2 n).
        List<Object[]> rows = new ArrayList<>(BATCH);
        for (int t = 0; t < trees; t++) {
            for (int n = 1; n <= perTree; n++) {
                int level = 31 - Integer.numberOfLeadingZeros(n);
                boolean leaf = level == depth;
                rows.add(new Object[] {code(offset + t, n, level, depth), "G" + (n % 1000),
                        "생성 품목 %d-%d".formatted(offset + t, n), level == 0 ? "FG" : leaf ? "PART" : "ASSY",
                        leaf ? "BUY" : "MAKE", leaf ? 8 + n % 9 : 0, leaf ? n % 5 : 0, leaf ? 1 + n % 3 * 5 : 1,
                        level, leaf ? suppliers.get(n % suppliers.size()) : null});
                flushIfFull(rows, ITEM_SQL);
            }
        }
        flush(rows, ITEM_SQL);

        // BOM: 부모(n/2) → 자식(n). 방금 넣은 품목의 id를 코드로 찾아 잇는다.
        Map<String, Long> ids = new java.util.HashMap<>();
        jdbc.query("SELECT id, item_code FROM item WHERE item_code LIKE '_-G%'",
                rs -> { ids.put(rs.getString(2), rs.getLong(1)); });
        for (int t = 0; t < trees; t++) {
            for (int n = 2; n <= perTree; n++) {
                int level = 31 - Integer.numberOfLeadingZeros(n);
                rows.add(new Object[] {ids.get(code(offset + t, n / 2, level - 1, depth)),
                        ids.get(code(offset + t, n, level, depth)), 1 + n % 3});
                flushIfFull(rows, BOM_SQL);
            }
        }
        flush(rows, BOM_SQL);
        jdbc.update("""
                INSERT INTO inventory (item_id, on_hand_qty, version)
                SELECT i.id, 0, 0 FROM item i
                WHERE i.item_code LIKE 'P-G%' AND NOT EXISTS (SELECT 1 FROM inventory v WHERE v.item_id = i.id)
                """);
        jdbc.update("""
                INSERT INTO item_supplier (item_id, supplier_id, unit_price, priority)
                SELECT i.id, i.default_supplier_id, 1000 + (i.id % 50) * 100, 1 FROM item i
                WHERE i.item_code LIKE 'P-G%'
                  AND NOT EXISTS (SELECT 1 FROM item_supplier s WHERE s.item_id = i.id)
                """);
        jdbc.update("""
                INSERT INTO spec (spec_code, fg_item_id, name)
                SELECT CONCAT('SPEC-G', SUBSTRING(i.item_code, 4, 5)), i.id, CONCAT('생성 사양 ', SUBSTRING(i.item_code, 4, 5))
                FROM item i
                WHERE i.item_code LIKE 'V-G%'
                  AND NOT EXISTS (SELECT 1 FROM spec s WHERE s.fg_item_id = i.id)
                """);
        report("제품 트리 %d개(품목 %d개, 깊이 %d, BOM %d행)".formatted(trees, trees * perTree, depth,
                trees * (perTree - 1)), started);
        return trees;
    }

    private static final String BOM_SQL = """
            INSERT INTO bom (parent_item_id, child_item_id, qty_per, option_code, valid_from)
            VALUES (?, ?, ?, NULL, '2026-01-01')
            """;
    private static final String ITEM_SQL = """
            INSERT INTO item (item_code, short_code, name, item_type, procurement_type, lead_time_hours, safety_stock,
                              lot_size, low_level_code, default_supplier_id, active, created_at, updated_at)
            VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, TRUE, NOW(3), NOW(3))
            """;

    /** V-G00012-1(완성품), A-G00012-5(중간), P-G00012-97(맨 아래). 뒤 숫자는 트리 안의 번호다. */
    static String code(int tree, int n, int level, int depth) {
        String prefix = level == 0 ? "V" : level == depth ? "P" : "A";
        return "%s-G%05d-%d".formatted(prefix, tree, n);
    }

    /** 만든 사양에 고르게 OPEN 계획을 넣는다. 납기는 업무 시각 + 6~66시간(MRP가 보는 72시간 안). */
    public void plans(int plans) {
        long started = System.nanoTime();
        List<Long> specs = jdbc.queryForList("SELECT id FROM spec WHERE spec_code LIKE 'SPEC-G%' ORDER BY id",
                Long.class);
        if (specs.isEmpty()) {
            throw new IllegalStateException("만든 사양이 없습니다. --items로 제품 트리를 먼저 만드세요");
        }
        int offset = count("SELECT COUNT(*) FROM production_plan WHERE plan_no LIKE 'PP-GEN-%'");
        List<Object[]> rows = new ArrayList<>(BATCH);
        for (int i = 0; i < plans; i++) {
            rows.add(new Object[] {"PP-GEN-%06d".formatted(offset + i + 1), specs.get(i % specs.size()), 1 + i % 5,
                    Timestamp.valueOf(CLOCK.plusHours(6 + i % 61))});
        }
        flush(rows, """
                INSERT INTO production_plan (plan_no, spec_id, qty, produced_qty, due_at, status, created_at)
                VALUES (?, ?, ?, 0, ?, 'OPEN', NOW(3))
                """);
        report("생산계획 %d건(사양 %d개에 고르게)".formatted(plans, Math.min(plans, specs.size())), started);
    }

    /**
     * 차량과 LOT 사용 이력을 만든다. 차 1대에 8행(품목 여섯 가지), LOT 하나는 vehiclesPerLot대에 쓰인다.
     * LOT은 다 쓴 것(DEPLETED, 잔량 0)이라 현재고에 영향을 주지 않는다.
     */
    public void trace(int vehicles, int vehiclesPerLot) {
        long started = System.nanoTime();
        Long specId = jdbc.queryForObject("SELECT id FROM spec WHERE spec_code = 'DA1-STD'", Long.class);
        int offset = count("SELECT COUNT(*) FROM vehicle WHERE vin LIKE 'KGEN%'");
        jdbc.update("""
                INSERT INTO production_plan (plan_no, spec_id, qty, produced_qty, due_at, status, created_at)
                VALUES (?, ?, ?, ?, '2026-11-30 22:00:00', 'DONE', NOW(3))
                """, "PP-GEN-TRACE-%d".formatted(offset), specId, vehicles, vehicles);
        Long planId = jdbc.queryForObject("SELECT id FROM production_plan WHERE plan_no = ?", Long.class,
                "PP-GEN-TRACE-%d".formatted(offset));

        // 차량: 시드 시각 이전에 1분 간격으로 만든 것으로 한다. seq는 실제 생산 순번과 겹치지 않게 큰 수에서 시작한다.
        List<Object[]> rows = new ArrayList<>(BATCH);
        for (int i = 0; i < vehicles; i++) {
            int no = offset + i + 1;
            rows.add(new Object[] {"KGEN%08d".formatted(no), specId, planId,
                    Timestamp.valueOf(CLOCK.minusDays(1).minusMinutes(vehicles - i)), 10_000_000 + no});
            flushIfFull(rows, VEHICLE_SQL);
        }
        flush(rows, VEHICLE_SQL);

        int lotsPerSlot = (vehicles + vehiclesPerLot - 1) / vehiclesPerLot;
        // 이미 만든 것이 있으면 그 뒤 번호부터 쓴다(슬롯마다 같은 수라 0번 슬롯만 센다)
        int lotOffset = count("SELECT COUNT(*) FROM lot WHERE lot_no LIKE 'GEN-0-%'");
        List<Long> itemIds = TRACE_ITEMS.stream().map(this::itemId).toList();
        for (int slot = 0; slot < TRACE_ITEMS.size(); slot++) {
            for (int l = 0; l < lotsPerSlot; l++) {
                rows.add(new Object[] {"GEN-%d-%07d".formatted(slot, lotOffset + l + 1), itemIds.get(slot),
                        vehiclesPerLot, Timestamp.valueOf(CLOCK.minusDays(2))});
                flushIfFull(rows, LOT_SQL);
            }
        }
        flush(rows, LOT_SQL);

        // 방금 만든 차와 LOT의 id를 순서대로 읽어 사용 이력을 잇는다.
        List<Long> vehicleIds = jdbc.queryForList(
                "SELECT id FROM vehicle WHERE seq > ? ORDER BY seq", Long.class, 10_000_000 + offset);
        for (int slot = 0; slot < TRACE_ITEMS.size(); slot++) {
            List<Long> lotIds = jdbc.queryForList("SELECT id FROM lot WHERE lot_no LIKE ? AND lot_no > ? ORDER BY lot_no",
                    Long.class, "GEN-%d-%%".formatted(slot), "GEN-%d-%07d".formatted(slot, lotOffset));
            for (int i = 0; i < vehicleIds.size(); i++) {
                rows.add(new Object[] {vehicleIds.get(i), lotIds.get(i / vehiclesPerLot), itemIds.get(slot)});
                flushIfFull(rows, CONSUMPTION_SQL);
            }
        }
        flush(rows, CONSUMPTION_SQL);
        report("차량 %d대, LOT %d개, lot_consumption %d행".formatted(vehicles, lotsPerSlot * TRACE_ITEMS.size(),
                vehicles * TRACE_ITEMS.size()), started);
    }

    private static final String VEHICLE_SQL =
            "INSERT INTO vehicle (vin, spec_id, production_plan_id, produced_at, seq) VALUES (?, ?, ?, ?, ?)";
    private static final String LOT_SQL = """
            INSERT INTO lot (lot_no, item_id, supplier_id, goods_receipt_id, received_qty, remaining_qty, status, received_at)
            VALUES (?, ?, NULL, NULL, ?, 0, 'DEPLETED', ?)
            """;
    private static final String CONSUMPTION_SQL =
            "INSERT INTO lot_consumption (vehicle_id, lot_id, item_id, qty) VALUES (?, ?, ?, 1)";

    /** DA1-STD를 cars대 만들 수 있는 재고(품목마다 LOT 하나)와 계획 하나를 넣는다. 재고 이력도 남긴다. */
    public void stock(int cars) {
        long started = System.nanoTime();
        int offset = count("SELECT COUNT(*) FROM production_plan WHERE plan_no LIKE 'PP-GEN-PROD-%'");
        PER_CAR.forEach((itemCode, perCar) -> {
            Long itemId = itemId(itemCode);
            int qty = perCar * cars;
            String lotNo = "GEN-STOCK-%s-%d".formatted(itemCode.substring(2), offset + 1);
            jdbc.update("""
                    INSERT INTO lot (lot_no, item_id, supplier_id, goods_receipt_id, received_qty, remaining_qty, status, received_at)
                    VALUES (?, ?, NULL, NULL, ?, ?, 'AVAILABLE', '2026-12-01 00:00:00')
                    """, lotNo, itemId, qty, qty);
            Long lotId = jdbc.queryForObject("SELECT id FROM lot WHERE lot_no = ?", Long.class, lotNo);
            jdbc.update("UPDATE inventory SET on_hand_qty = on_hand_qty + ? WHERE item_id = ?", qty, itemId);
            jdbc.update("""
                    INSERT INTO inventory_tx (item_id, lot_id, tx_type, qty, ref_type, ref_id, business_at, created_at)
                    VALUES (?, ?, 'ADJUST', ?, 'INIT', ?, '2026-12-01 00:00:00', NOW(3))
                    """, itemId, lotId, qty, lotId);
        });
        jdbc.update("""
                INSERT INTO production_plan (plan_no, spec_id, qty, produced_qty, due_at, status, created_at)
                SELECT ?, id, ?, 0, '2026-12-31 22:00:00', 'OPEN', NOW(3) FROM spec WHERE spec_code = 'DA1-STD'
                """, "PP-GEN-PROD-%d".formatted(offset + 1), cars);
        report("DA1-STD %d대분 재고와 계획".formatted(cars), started);
    }

    private Long itemId(String itemCode) {
        return jdbc.queryForObject("SELECT id FROM item WHERE item_code = ?", Long.class, itemCode);
    }

    private int count(String sql) {
        Integer value = jdbc.queryForObject(sql, Integer.class);
        return value == null ? 0 : value;
    }

    private void flushIfFull(List<Object[]> rows, String sql) {
        if (rows.size() >= BATCH) {
            flush(rows, sql);
        }
    }

    private void flush(List<Object[]> rows, String sql) {
        if (!rows.isEmpty()) {
            jdbc.batchUpdate(sql, rows);
            rows.clear();
        }
    }

    private static void report(String what, long startedNanos) {
        System.out.printf("%s: %.1f초%n", what, (System.nanoTime() - startedNanos) / 1e9);
    }
}
