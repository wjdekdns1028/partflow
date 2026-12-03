/** 최근 eventId를 기억해 중복 이벤트를 걸러낸다(6.4, 최근 500개). */
export class RecentIds {
  private readonly ids = new Set<string>();
  private readonly order: string[] = [];

  constructor(private readonly capacity = 500) {}

  /** 처음 보는 id면 기억하고 true, 이미 본 id면 false. */
  add(id: string): boolean {
    if (this.ids.has(id)) {
      return false;
    }
    this.ids.add(id);
    this.order.push(id);
    if (this.order.length > this.capacity) {
      const oldest = this.order.shift();
      if (oldest !== undefined) {
        this.ids.delete(oldest);
      }
    }
    return true;
  }
}
