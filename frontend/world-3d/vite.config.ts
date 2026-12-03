import { defineConfig } from 'vite';

// 5173 고정: 부품다있소와 시뮬레이터가 이 출처(http://localhost:5173)에만 CORS와 /ws 연결을 허용한다.
export default defineConfig({
  server: { port: 5173, strictPort: true },
  preview: { port: 5173, strictPort: true },
});
