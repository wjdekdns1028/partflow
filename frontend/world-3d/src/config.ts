/**
 * 접속 주소. 기본값은 로컬 실행 기준이고, 빌드 인자(VITE_PARTFLOW_URL, VITE_SIM_URL)로 바꾼다.
 * 3D 월드는 부품다있소에서는 읽기만 하고(스냅샷·패널·이벤트), 배속과 사건은 시뮬레이터에 부탁한다.
 */
const partflow = (import.meta.env.VITE_PARTFLOW_URL as string | undefined) ?? 'http://localhost:8080';
const sim = (import.meta.env.VITE_SIM_URL as string | undefined) ?? 'http://localhost:8081';

export const config = {
  partflowUrl: partflow,
  simUrl: sim,
  wsUrl: partflow.replace(/^http/, 'ws') + '/ws',
  topic: '/topic/world',
  reconnectMs: 5000,
};
