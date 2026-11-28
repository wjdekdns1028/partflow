-- M2: MRP 경계 판정용 직전 clock 호출 시각, 번호 일련번호 (docs/requirements.md 3.1.1)

ALTER TABLE business_clock ADD COLUMN last_clock_at DATETIME NULL;   -- 직전 POST /api/sim/clock의 가상 시각
UPDATE business_clock SET last_clock_at = sim_time WHERE id = 1;     -- 첫 호출의 직전 시각은 시드 값

CREATE TABLE number_sequence (
  seq_key VARCHAR(40) PRIMARY KEY,                 -- 예: PP-261201, PO-261201
  last_no INT NOT NULL                             -- 행 잠금으로 하나씩 올린다
);
