package com.daun.partflow.mrp.batch;

import com.daun.partflow.mrp.application.MrpProperties;
import com.daun.partflow.mrp.infra.MrpMapper;
import com.daun.partflow.mrp.infra.MrpRows.NettingInput;
import java.util.concurrent.CopyOnWriteArrayList;
import org.springframework.batch.core.configuration.annotation.StepScope;
import org.springframework.batch.item.database.AbstractPagingItemReader;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Step 2의 리더: 총소요 행을 LLC 오름차순으로 한 페이지(500건)씩 읽는다.
 *
 * <p>MyBatis가 제공하는 배치용 페이징 리더는 BATCH 실행 방식을 쓰는데, 같은 청크 트랜잭션 안에서
 * 일반 매퍼(라이터)와 함께 쓰면 "실행 방식을 바꿀 수 없다"는 오류가 난다. 그래서 일반 매퍼로
 * 페이지를 읽는 리더를 직접 두었다. 정렬 기준(LLC, 품목 id)은 라이터가 행을 고쳐도 바뀌지 않는다.
 */
@Component
@StepScope
public class NettingReader extends AbstractPagingItemReader<NettingInput> {

    private final MrpMapper mrpMapper;
    private final Long runId;

    public NettingReader(MrpMapper mrpMapper,
            @Value("#{jobParameters['" + MrpJobParams.RUN_ID + "']}") Long runId, MrpProperties properties) {
        this.mrpMapper = mrpMapper;
        this.runId = runId;
        setName("nettingReader");
        setPageSize(properties.chunkSize());
    }

    @Override
    protected void doReadPage() {
        if (results == null) {
            results = new CopyOnWriteArrayList<>();
        } else {
            results.clear();
        }
        results.addAll(mrpMapper.findNettingInputs(runId, getPage() * getPageSize(), getPageSize()));
    }
}
