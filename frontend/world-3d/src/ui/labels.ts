/** 서버가 준 상태 코드를 화면 글자로 바꾼다(표시 형식). */

const LINE: Record<string, string> = { RUNNING: '가동 중', STOPPED: '정지' };
const SUPPLIER: Record<string, string> = { ACTIVE: '정상', HALTED: '공급 중단' };

export const lineLabel = (status: string): string => LINE[status] ?? status;
export const supplierLabel = (status: string): string => SUPPLIER[status] ?? status;
export const isBadLine = (status: string): boolean => status !== 'RUNNING';
export const isBadSupplier = (status: string): boolean => status !== 'ACTIVE';
