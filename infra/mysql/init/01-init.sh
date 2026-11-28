#!/bin/bash
# MySQL 인스턴스 1개에 스키마 2개와 계정 2개를 만든다(요구사항 2.1).
# 데이터 볼륨이 비어 있을 때 한 번만 실행된다.
set -euo pipefail

mysql -uroot -p"${MYSQL_ROOT_PASSWORD}" <<SQL
CREATE DATABASE IF NOT EXISTS partflow CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;
CREATE DATABASE IF NOT EXISTS erp CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;

CREATE USER IF NOT EXISTS 'partflow'@'%' IDENTIFIED BY '${PARTFLOW_DB_PASSWORD}';
CREATE USER IF NOT EXISTS 'erp'@'%' IDENTIFIED BY '${ERP_DB_PASSWORD}';

GRANT ALL PRIVILEGES ON partflow.* TO 'partflow'@'%';
GRANT ALL PRIVILEGES ON erp.* TO 'erp'@'%';
FLUSH PRIVILEGES;
SQL
