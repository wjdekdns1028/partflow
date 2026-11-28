package com.daun.partflow.master.domain;

/**
 * 품목이 다른 곳에서 쓰이는지 묻는 창구. master가 bom에 의존하지 않도록
 * 인터페이스는 master에 두고 구현은 bom이 제공한다.
 */
public interface ItemUsageChecker {

    boolean isUsedInBom(Long itemId);
}
