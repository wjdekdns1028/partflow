package com.daun.partflow.bom.application;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * partflow.bom.* 설정.
 *
 * @param explodeStrategy 정전개 방식. 기본은 RECURSIVE(DB의 WITH RECURSIVE)이고, MEMORY는 8.2의 비교 측정용이다
 */
@ConfigurationProperties("partflow.bom")
public record BomProperties(ExplodeStrategy explodeStrategy) {

    public enum ExplodeStrategy {
        /** 루트 아래만 DB가 재귀로 내려간다. */
        RECURSIVE,
        /** 조건에 맞는 BOM 행을 전부 읽어 메모리에서 트리를 만든다. */
        MEMORY
    }

    public BomProperties {
        if (explodeStrategy == null) {
            explodeStrategy = ExplodeStrategy.RECURSIVE;
        }
    }
}
