import { config } from '../config';
import type { FactoryPanel, RecallPage, Snapshot, SupplierPanel } from '../types';

/** 부품다있소 조회 API(읽기만). */
async function get<T>(path: string): Promise<T> {
  const response = await fetch(config.partflowUrl + path, { headers: { Accept: 'application/json' } });
  if (!response.ok) {
    throw new Error(`${path} → HTTP ${response.status}`);
  }
  return (await response.json()) as T;
}

export const api = {
  snapshot: (): Promise<Snapshot> => get('/api/world/snapshot'),
  factory: (): Promise<FactoryPanel> => get('/api/world/factory'),
  supplier: (code: string): Promise<SupplierPanel> => get(`/api/world/suppliers/${encodeURIComponent(code)}`),
  recalls: (): Promise<RecallPage> => get('/api/recalls?page=0&size=12'),
};
