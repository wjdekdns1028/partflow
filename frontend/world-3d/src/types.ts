/** 부품다있소가 주는 값의 모양(요구사항 6.4~6.7). 시각은 "2026-12-02T09:00:00" 같은 가상 시각 문자열이다. */

export interface Snapshot {
  simTime: string;
  speed: number;
  line: { status: string; reason: string | null };
  producedTotal: number;
  suppliers: { code: string; name: string; status: string }[];
  inTransit: { deliveryNo: string; supplierCode: string; shippedAt: string; eta: string; late: boolean }[];
  recentVehicles: { vin: string; seq: number; specCode: string; producedAt: string; recall: boolean }[];
  openIssues: { issueNo: string; lotNo: string; supplierCode: string | null }[];
  suspects: { lotNo: string; supplierCode: string | null; claimCount: number }[];
}

/** 이벤트 봉투(6.4). payload의 모양은 type마다 다르다(6.5). */
export interface WorldEvent {
  eventId: string;
  type: string;
  simTime: string;
  payload: Record<string, unknown>;
}

export interface FactoryPanel {
  line: { status: string; reason: string | null; changedAt: string };
  items: { itemCode: string; name: string; onHandQty: number; vehiclesCovered: number | null }[];
  openOrders: {
    poNo: string; supplierCode: string; itemCode: string; qty: number; receivedQty: number;
    status: string; needBy: string; late: boolean;
  }[];
}

export interface SupplierPanel {
  code: string;
  name: string;
  status: string;
  deliveryCount: number;
  lateCount: number;
  recentLots: {
    lotNo: string; itemCode: string; receivedQty: number; remainingQty: number; status: string; receivedAt: string;
  }[];
  notices: { type: string; fromAt: string; toAt: string | null; message: string | null }[];
}

export interface RecallPage {
  content: { vin: string; specCode: string; producedAt: string; lotNos: string[]; issueNos: string[] }[];
  totalElements: number;
}

export type ConnectionStatus = 'connecting' | 'connected' | 'reconnecting';
