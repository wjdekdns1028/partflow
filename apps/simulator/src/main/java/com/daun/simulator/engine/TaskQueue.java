package com.daun.simulator.engine;

import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.PriorityQueue;

/**
 * 가상 시각 기준 작업 큐(FR-SIM-03). 시각이 같으면 먼저 예약한 작업이 먼저다.
 * 순서가 실행마다 같아야 같은 시드에서 같은 흐름이 나온다.
 */
public class TaskQueue {

    public record ScheduledTask(LocalDateTime at, long seq, String name, Task task) {
    }

    private final PriorityQueue<ScheduledTask> queue = new PriorityQueue<>(
            Comparator.comparing(ScheduledTask::at).thenComparingLong(ScheduledTask::seq));
    private long nextSeq;

    public void add(LocalDateTime at, String name, Task task) {
        queue.add(new ScheduledTask(at, nextSeq++, name, task));
    }

    /** 가장 이른 작업. 꺼내지는 않는다. 없으면 null. */
    public ScheduledTask peek() {
        return queue.peek();
    }

    public void remove(ScheduledTask task) {
        queue.remove(task);
    }

    public int size() {
        return queue.size();
    }

    public void clear() {
        queue.clear();
        nextSeq = 0;
    }
}
