-- 가상 ERP 스키마 (docs/requirements.md 7.4). 받은 전표를 멱등키 기준으로 한 번만 저장한다.
CREATE TABLE erp_document (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  idempotency_key VARCHAR(60) NOT NULL UNIQUE,
  doc_type VARCHAR(30) NOT NULL,
  payload JSON NOT NULL,
  received_at DATETIME(3) NOT NULL,
  KEY idx_doc_type (doc_type, id)
);
