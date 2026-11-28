-- M3: 입고 직후 재고 (docs/requirements.md 3.1.1)
-- 같은 deliveryNo의 재요청에 처음과 같은 본문(onHandQty)을 돌려주고, GOODS_RECEIVED 이벤트에 싣는다.

ALTER TABLE goods_receipt ADD COLUMN on_hand_after INT NOT NULL DEFAULT 0;
