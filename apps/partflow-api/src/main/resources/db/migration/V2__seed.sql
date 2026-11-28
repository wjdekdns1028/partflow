-- 기초 데이터 (docs/requirements.md 3.3)
-- 차종 다운 DA1, 사양 DA1-STD(FABRIC)·DA1-PRM(LEATHER). 초기재고는 MRP 골든 테스트(9.2) 기준.

-- 협력사 6곳
INSERT INTO supplier (supplier_code, name, status, created_at, updated_at) VALUES
  ('SUP-01', '대한시트',   'ACTIVE', NOW(3), NOW(3)),
  ('SUP-02', '한빛트림',   'ACTIVE', NOW(3), NOW(3)),
  ('SUP-03', '성진프레스', 'ACTIVE', NOW(3), NOW(3)),
  ('SUP-04', '동아전장',   'ACTIVE', NOW(3), NOW(3)),
  ('SUP-05', '세진타이어', 'ACTIVE', NOW(3), NOW(3)),
  ('SUP-06', '우진볼트',   'ACTIVE', NOW(3), NOW(3));

-- 품목 10개. low_level_code는 FR-BOM-07의 결과값(V-DA1 0, A-SEAT·A-DOOR·P-TIR 1, 나머지 2)
INSERT INTO item (item_code, short_code, name, item_type, procurement_type, lead_time_hours, safety_stock, lot_size, low_level_code, default_supplier_id, active, created_at, updated_at)
SELECT v.item_code, v.short_code, v.name, v.item_type, v.procurement_type, v.lead_time_hours, v.safety_stock, v.lot_size, v.llc, s.id, TRUE, NOW(3), NOW(3)
FROM (
            SELECT 'V-DA1' item_code, 'DA1' short_code, '다운 DA1' name, 'FG' item_type, 'MAKE' procurement_type, 0 lead_time_hours, 0 safety_stock, 1 lot_size, 0 llc, CAST(NULL AS CHAR) supplier_code
  UNION ALL SELECT 'A-SEAT', 'SEAT', '시트 모듈',     'ASSY', 'MAKE',  0,  0,   1, 1, NULL
  UNION ALL SELECT 'A-DOOR', 'DOOR', '도어 모듈',     'ASSY', 'MAKE',  0,  0,   1, 1, NULL
  UNION ALL SELECT 'P-FRM',  'FRM',  '시트 프레임',   'PART', 'BUY',  12,  5,   1, 2, 'SUP-01'
  UNION ALL SELECT 'P-FAB',  'FAB',  '직물 시트커버', 'PART', 'BUY',  10,  4,   1, 2, 'SUP-02'
  UNION ALL SELECT 'P-LEA',  'LEA',  '가죽 시트커버', 'PART', 'BUY',  10,  2,   1, 2, 'SUP-02'
  UNION ALL SELECT 'P-PNL',  'PNL',  '도어 패널',     'PART', 'BUY',  14,  8,   1, 2, 'SUP-03'
  UNION ALL SELECT 'P-MTR',  'MTR',  '윈도 모터',     'PART', 'BUY',  16,  8,   1, 2, 'SUP-04'
  UNION ALL SELECT 'P-TIR',  'TIR',  '타이어',        'PART', 'BUY',  10,  8,   4, 1, 'SUP-05'
  UNION ALL SELECT 'P-BLT',  'BLT',  '볼트 M8',       'PART', 'BUY',   6, 50, 100, 2, 'SUP-06'
) v
LEFT JOIN supplier s ON s.supplier_code = v.supplier_code;

-- 품목별 협력사 단가 (10.3)
INSERT INTO item_supplier (item_id, supplier_id, unit_price, priority)
SELECT i.id, i.default_supplier_id, v.unit_price, 1
FROM (
            SELECT 'P-FRM' item_code, 150000.00 unit_price
  UNION ALL SELECT 'P-FAB',  80000.00
  UNION ALL SELECT 'P-LEA', 250000.00
  UNION ALL SELECT 'P-PNL', 120000.00
  UNION ALL SELECT 'P-MTR',  60000.00
  UNION ALL SELECT 'P-TIR', 150000.00
  UNION ALL SELECT 'P-BLT',    200.00
) v
JOIN item i ON i.item_code = v.item_code;

-- 사양 2개와 옵션
INSERT INTO spec (spec_code, fg_item_id, name)
SELECT v.spec_code, i.id, v.name
FROM (
            SELECT 'DA1-STD' spec_code, '다운 DA1 스탠다드' name
  UNION ALL SELECT 'DA1-PRM', '다운 DA1 프리미엄'
) v
JOIN item i ON i.item_code = 'V-DA1';

INSERT INTO spec_option (spec_id, option_code)
SELECT s.id, v.option_code
FROM (
            SELECT 'DA1-STD' spec_code, 'FABRIC' option_code
  UNION ALL SELECT 'DA1-PRM', 'LEATHER'
) v
JOIN spec s ON s.spec_code = v.spec_code;

-- BOM 11행 (option_code NULL = 공통)
INSERT INTO bom (parent_item_id, child_item_id, qty_per, option_code, valid_from)
SELECT p.id, c.id, v.qty_per, v.option_code, '2026-01-01'
FROM (
            SELECT 'V-DA1' parent_code, 'A-SEAT' child_code, 2 qty_per, CAST(NULL AS CHAR) option_code
  UNION ALL SELECT 'V-DA1',  'A-DOOR',  4, NULL
  UNION ALL SELECT 'V-DA1',  'P-TIR',   4, NULL
  UNION ALL SELECT 'V-DA1',  'P-BLT',  20, NULL
  UNION ALL SELECT 'A-SEAT', 'P-FRM',   1, NULL
  UNION ALL SELECT 'A-SEAT', 'P-FAB',   1, 'FABRIC'
  UNION ALL SELECT 'A-SEAT', 'P-LEA',   1, 'LEATHER'
  UNION ALL SELECT 'A-SEAT', 'P-BLT',   8, NULL
  UNION ALL SELECT 'A-DOOR', 'P-PNL',   1, NULL
  UNION ALL SELECT 'A-DOOR', 'P-MTR',   1, NULL
  UNION ALL SELECT 'A-DOOR', 'P-BLT',   6, NULL
) v
JOIN item p ON p.item_code = v.parent_code
JOIN item c ON c.item_code = v.child_code;

-- 초기재고: BUY 품목 7개. 품목당 INIT LOT 1개와 inventory_tx(ADJUST, INIT) 1줄
INSERT INTO inventory (item_id, on_hand_qty, version)
SELECT i.id, v.qty, 0
FROM (
            SELECT 'P-FRM' item_code, 6 qty
  UNION ALL SELECT 'P-FAB',  40
  UNION ALL SELECT 'P-LEA',   2
  UNION ALL SELECT 'P-PNL',  12
  UNION ALL SELECT 'P-MTR',  10
  UNION ALL SELECT 'P-TIR',  20
  UNION ALL SELECT 'P-BLT', 150
) v
JOIN item i ON i.item_code = v.item_code;

INSERT INTO lot (lot_no, item_id, supplier_id, goods_receipt_id, received_qty, remaining_qty, status, received_at)
SELECT CONCAT(i.short_code, '-INIT-001'), i.id, i.default_supplier_id, NULL, inv.on_hand_qty, inv.on_hand_qty, 'AVAILABLE', '2026-12-01 00:00:00'
FROM inventory inv
JOIN item i ON i.id = inv.item_id;

INSERT INTO inventory_tx (item_id, lot_id, tx_type, qty, ref_type, ref_id, business_at, created_at)
SELECT l.item_id, l.id, 'ADJUST', l.received_qty, 'INIT', l.id, '2026-12-01 00:00:00', NOW(3)
FROM lot l;

-- 1행짜리 테이블의 초기값. /api/admin/reset도 같은 값으로 복원한다.
INSERT INTO line_status (id, status, reason, changed_at) VALUES (1, 'RUNNING', NULL, '2026-12-01 06:00:00');
INSERT INTO business_clock (id, sim_time, speed, updated_at) VALUES (1, '2026-12-01 06:00:00', 0, NOW(3));
