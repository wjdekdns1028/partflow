-- 로컬 실행용 시드(docs/requirements.md 3.3). local 프로필에서만 읽는다. 테스트는 쓰지 않는다.
-- 시뮬레이터가 첫날부터 생산할 수 있게 초기재고를 차 48대분(대당 소요량 x 48)으로 키운다.
-- 새 LOT을 만들지 않고 INIT LOT의 수량을 바꾼다. 반복 마이그레이션이라 여러 번 실행돼도 결과가 같다.

UPDATE lot l
JOIN item i ON i.id = l.item_id
JOIN (
            SELECT 'P-FRM' item_code,   96 qty
  UNION ALL SELECT 'P-FAB',   96
  UNION ALL SELECT 'P-LEA',   96
  UNION ALL SELECT 'P-PNL',  192
  UNION ALL SELECT 'P-MTR',  192
  UNION ALL SELECT 'P-TIR',  192
  UNION ALL SELECT 'P-BLT', 2880
) v ON v.item_code = i.item_code
SET l.received_qty = v.qty, l.remaining_qty = v.qty, l.status = 'AVAILABLE'
WHERE l.lot_no = CONCAT(i.short_code, '-INIT-001');

-- 재고와 초기재고 이력을 LOT에 맞춘다(재고 = AVAILABLE LOT 잔량 합, 3.2).
UPDATE inventory inv
JOIN item i ON i.id = inv.item_id
JOIN lot l ON l.item_id = inv.item_id AND l.lot_no = CONCAT(i.short_code, '-INIT-001')
SET inv.on_hand_qty = l.received_qty;

UPDATE inventory_tx tx
JOIN lot l ON l.id = tx.lot_id
SET tx.qty = l.received_qty
WHERE tx.ref_type = 'INIT';

-- 안전재고를 하루 생산분으로 올린다(시뮬레이션 전용. 기본 시드 V2의 값은 차 2대분 안팎이다).
-- 라인은 열린 계획이 있으면 납기보다 먼저 만들기 시작하므로(하루 최대 16대), 안전재고가 2대분이면 아침마다
-- 그날 납품이 올 때까지 라인이 선다. 대당 소요량 x 16대, 시트커버는 사양별 하루 최대 주문(직물 12대, 가죽 5대)분이다.
UPDATE item i
JOIN (
            SELECT 'P-FRM' item_code,  32 qty
  UNION ALL SELECT 'P-FAB',  24
  UNION ALL SELECT 'P-LEA',  10
  UNION ALL SELECT 'P-PNL',  64
  UNION ALL SELECT 'P-MTR',  64
  UNION ALL SELECT 'P-TIR',  64
  UNION ALL SELECT 'P-BLT', 960
) v ON v.item_code = i.item_code
SET i.safety_stock = v.qty;
