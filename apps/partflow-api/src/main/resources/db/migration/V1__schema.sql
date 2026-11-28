-- 부품다있소 스키마 (docs/requirements.md 3.1)
-- 마스터
CREATE TABLE supplier (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  supplier_code VARCHAR(20) NOT NULL UNIQUE,      -- SUP-01
  name VARCHAR(50) NOT NULL,
  status ENUM('ACTIVE','HALTED') NOT NULL DEFAULT 'ACTIVE',
  created_at DATETIME(3) NOT NULL, updated_at DATETIME(3) NOT NULL
);
CREATE TABLE item (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  item_code VARCHAR(30) NOT NULL UNIQUE,          -- V-DA1, A-SEAT, P-MTR
  short_code VARCHAR(5) NOT NULL,                  -- LOT 번호용: MTR
  name VARCHAR(100) NOT NULL,
  item_type ENUM('FG','ASSY','PART') NOT NULL,
  procurement_type ENUM('MAKE','BUY') NOT NULL,
  lead_time_hours INT NOT NULL DEFAULT 0,
  safety_stock INT NOT NULL DEFAULT 0,
  lot_size INT NOT NULL DEFAULT 1,                 -- 발주 단위
  low_level_code INT NOT NULL DEFAULT 0,
  default_supplier_id BIGINT NULL,
  active BOOLEAN NOT NULL DEFAULT TRUE,
  created_at DATETIME(3) NOT NULL, updated_at DATETIME(3) NOT NULL,
  CONSTRAINT fk_item_supplier FOREIGN KEY (default_supplier_id) REFERENCES supplier(id)
);
CREATE TABLE item_supplier (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  item_id BIGINT NOT NULL, supplier_id BIGINT NOT NULL,
  unit_price DECIMAL(12,2) NOT NULL,
  priority INT NOT NULL DEFAULT 1,
  UNIQUE KEY uk_item_supplier (item_id, supplier_id)
);
CREATE TABLE spec (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  spec_code VARCHAR(30) NOT NULL UNIQUE,          -- DA1-STD, DA1-PRM
  fg_item_id BIGINT NOT NULL,
  name VARCHAR(50) NOT NULL
);
CREATE TABLE spec_option (
  spec_id BIGINT NOT NULL, option_code VARCHAR(20) NOT NULL,   -- FABRIC, LEATHER
  PRIMARY KEY (spec_id, option_code)
);
CREATE TABLE bom (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  parent_item_id BIGINT NOT NULL, child_item_id BIGINT NOT NULL,
  qty_per INT NOT NULL,
  option_code VARCHAR(20) NULL,                    -- NULL = 공통
  valid_from DATE NOT NULL, valid_to DATE NOT NULL DEFAULT '9999-12-31',
  KEY idx_bom_parent (parent_item_id, valid_from),
  KEY idx_bom_child (child_item_id)
);

-- 재고·LOT
CREATE TABLE inventory (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  item_id BIGINT NOT NULL UNIQUE,                  -- 창고 1곳(MVP)
  on_hand_qty INT NOT NULL DEFAULT 0,
  version BIGINT NOT NULL DEFAULT 0,               -- 낙관적 락 전략용(기본은 비관적 락, 3.2)
  CONSTRAINT ck_inv_nonneg CHECK (on_hand_qty >= 0)
);
CREATE TABLE lot (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  lot_no VARCHAR(30) NOT NULL UNIQUE,             -- MTR-261205-001
  item_id BIGINT NOT NULL, supplier_id BIGINT NULL, goods_receipt_id BIGINT NULL,
  received_qty INT NOT NULL, remaining_qty INT NOT NULL,
  status ENUM('AVAILABLE','DEPLETED','QUARANTINED') NOT NULL,
  received_at DATETIME NOT NULL,
  KEY idx_lot_fifo (item_id, status, received_at, id)
);
CREATE TABLE inventory_tx (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  item_id BIGINT NOT NULL, lot_id BIGINT NULL,
  tx_type ENUM('GR','ISSUE','ADJUST') NOT NULL,
  qty INT NOT NULL,                                -- 입고 +, 출고 -
  ref_type VARCHAR(20) NOT NULL, ref_id BIGINT NOT NULL,
  business_at DATETIME NOT NULL, created_at DATETIME(3) NOT NULL,
  KEY idx_tx_item_time (item_id, business_at)
);

-- 계획·MRP
CREATE TABLE production_plan (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  plan_no VARCHAR(30) NOT NULL UNIQUE,
  spec_id BIGINT NOT NULL,
  qty INT NOT NULL, produced_qty INT NOT NULL DEFAULT 0,
  due_at DATETIME NOT NULL,
  status ENUM('OPEN','IN_PROGRESS','DONE','CANCELED') NOT NULL,
  created_at DATETIME(3) NOT NULL,
  KEY idx_plan_open (status, due_at)
);
CREATE TABLE mrp_run (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  run_no VARCHAR(30) NOT NULL UNIQUE,
  base_at DATETIME NOT NULL, horizon_hours INT NOT NULL,
  status ENUM('RUNNING','COMPLETED','FAILED') NOT NULL,
  planned_order_count INT NULL, duration_ms BIGINT NULL,
  started_at DATETIME(3) NOT NULL, finished_at DATETIME(3) NULL
);
CREATE TABLE mrp_result (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  mrp_run_id BIGINT NOT NULL, item_id BIGINT NOT NULL,
  low_level_code INT NOT NULL,
  gross_req INT NOT NULL, on_hand INT NOT NULL, scheduled_receipt INT NOT NULL,
  safety_stock INT NOT NULL, net_req INT NOT NULL, planned_qty INT NOT NULL,
  need_by DATETIME NULL, order_by DATETIME NULL, late BOOLEAN NOT NULL DEFAULT FALSE,
  UNIQUE KEY uk_result (mrp_run_id, item_id)
);

-- 구매·물류
CREATE TABLE purchase_order (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  po_no VARCHAR(30) NOT NULL UNIQUE,              -- PO-261205-0001
  supplier_id BIGINT NOT NULL, item_id BIGINT NOT NULL,
  qty INT NOT NULL, received_qty INT NOT NULL DEFAULT 0,
  unit_price DECIMAL(12,2) NOT NULL,
  status ENUM('CREATED','SENT','ACKED','SHIPPED','PARTIAL','RECEIVED','CANCELED') NOT NULL,
  mrp_run_id BIGINT NULL,
  urgent BOOLEAN NOT NULL DEFAULT FALSE,           -- 긴급 발주(수동 발주에서 지정)
  late BOOLEAN NOT NULL DEFAULT FALSE,             -- order_by가 이미 지난 발주
  order_by DATETIME NOT NULL, need_by DATETIME NOT NULL,
  version BIGINT NOT NULL DEFAULT 0,
  created_at DATETIME(3) NOT NULL,
  KEY idx_po_supplier_status (supplier_id, status),
  KEY idx_po_item_status (item_id, status)
);
CREATE TABLE delivery (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  delivery_no VARCHAR(30) NOT NULL UNIQUE,        -- 협력사가 부여, 멱등키
  po_id BIGINT NOT NULL, qty INT NOT NULL,
  shipped_at DATETIME NOT NULL, eta DATETIME NOT NULL,
  status ENUM('IN_TRANSIT','ARRIVED') NOT NULL
);
CREATE TABLE goods_receipt (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  gr_no VARCHAR(30) NOT NULL UNIQUE,
  delivery_id BIGINT NOT NULL UNIQUE,              -- 한 납품에 입고 한 번
  po_id BIGINT NOT NULL,
  pass_qty INT NOT NULL, fail_qty INT NOT NULL,
  lot_id BIGINT NULL,
  received_at DATETIME NOT NULL
);

-- 생산·추적·품질
CREATE TABLE vehicle (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  vin VARCHAR(20) NOT NULL UNIQUE,                -- KDA1S000123
  spec_id BIGINT NOT NULL, production_plan_id BIGINT NOT NULL,
  produced_at DATETIME NOT NULL,
  KEY idx_vehicle_time (produced_at)
);
CREATE TABLE lot_consumption (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  vehicle_id BIGINT NOT NULL, lot_id BIGINT NOT NULL, item_id BIGINT NOT NULL,
  qty INT NOT NULL,
  KEY idx_lc_lot (lot_id, vehicle_id),
  KEY idx_lc_vehicle (vehicle_id)
);
CREATE TABLE line_status (
  id TINYINT PRIMARY KEY,                          -- 항상 1행
  status ENUM('RUNNING','STOPPED') NOT NULL,
  reason VARCHAR(200) NULL, changed_at DATETIME NOT NULL
);
CREATE TABLE quality_issue (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  issue_no VARCHAR(30) NOT NULL UNIQUE,
  lot_id BIGINT NOT NULL,
  source ENUM('INSPECTION','SERVICE_CLAIM','SUPPLIER_NOTICE','LINE') NOT NULL,
  description VARCHAR(500) NOT NULL,
  status ENUM('OPEN','CLOSED') NOT NULL,
  disposition ENUM('SCRAP','RELEASE') NULL,        -- 종료 시 처분
  reported_at DATETIME NOT NULL, closed_at DATETIME NULL,
  KEY idx_qi_lot (lot_id)
);
CREATE TABLE service_claim (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  vehicle_id BIGINT NOT NULL, item_id BIGINT NOT NULL, lot_id BIGINT NULL,
  symptom VARCHAR(200) NOT NULL, claimed_at DATETIME NOT NULL,
  KEY idx_claim_lot_time (lot_id, claimed_at)
);
CREATE TABLE supplier_notice (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  supplier_id BIGINT NOT NULL,
  notice_type ENUM('HALT','DELAY','RESUME') NOT NULL,
  message VARCHAR(200) NULL,
  from_at DATETIME NOT NULL, to_at DATETIME NULL
);

-- 연계·시계
CREATE TABLE interface_outbox (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  event_type ENUM('PURCHASE_ORDER','PURCHASE_ORDER_CANCEL','GOODS_RECEIPT','PRODUCTION_DONE') NOT NULL,
  aggregate_id BIGINT NOT NULL,
  idempotency_key VARCHAR(60) NOT NULL UNIQUE,    -- GOODS_RECEIPT-123
  payload JSON NOT NULL,
  status ENUM('PENDING','RETRY','SENDING','SENT','FAILED') NOT NULL,
  retry_count INT NOT NULL DEFAULT 0,
  next_retry_at DATETIME(3) NOT NULL,              -- 실제 시각
  locked_until DATETIME(3) NULL,                   -- 실제 시각, SENDING 점유 만료
  last_error VARCHAR(500) NULL,
  created_at DATETIME(3) NOT NULL, sent_at DATETIME(3) NULL,
  KEY idx_outbox_relay (status, next_retry_at)
);
CREATE TABLE interface_log (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  outbox_id BIGINT NOT NULL,
  http_status INT NULL, error VARCHAR(500) NULL,
  duration_ms INT NOT NULL, requested_at DATETIME(3) NOT NULL,
  KEY idx_log_outbox (outbox_id)
);
CREATE TABLE business_clock (
  id TINYINT PRIMARY KEY,                          -- 항상 1행
  sim_time DATETIME NOT NULL, speed INT NOT NULL, updated_at DATETIME(3) NOT NULL
);
