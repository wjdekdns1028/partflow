-- V6 (M8): 전체 생산 순번. VIN의 순번과 같은 값이다(사양 구분 없이 1부터 이어진다).
-- 3D 월드가 주차칸과 차 색을 이 값으로 정한다(칸 = seq % 21, 색 = seq % 6). 새로고침해도 같은 자리에 같은 색으로 보인다.
ALTER TABLE vehicle ADD COLUMN seq INT NULL;
UPDATE vehicle SET seq = CAST(RIGHT(vin, 6) AS UNSIGNED);
ALTER TABLE vehicle MODIFY seq INT NOT NULL, ADD UNIQUE KEY uk_vehicle_seq (seq);
