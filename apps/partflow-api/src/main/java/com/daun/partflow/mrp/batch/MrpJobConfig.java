package com.daun.partflow.mrp.batch;

import com.daun.partflow.mrp.application.MrpProperties;
import com.daun.partflow.mrp.infra.MrpMapper;
import com.daun.partflow.mrp.infra.MrpRows.NettedRow;
import com.daun.partflow.mrp.infra.MrpRows.NettingInput;
import org.springframework.batch.core.Job;
import org.springframework.batch.core.Step;
import org.springframework.batch.core.job.builder.JobBuilder;
import org.springframework.batch.core.repository.JobRepository;
import org.springframework.batch.core.step.builder.StepBuilder;
import org.springframework.batch.item.ItemWriter;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.transaction.PlatformTransactionManager;

/**
 * mrpJob(FR-MRP-05).
 * <ol>
 *   <li>grossRequirementStep: 계획 읽기·전개·총소요 집계</li>
 *   <li>nettingStep: 품목별 네팅(chunk 크기는 partflow.mrp.chunk-size, 기본 500) → mrp_result 저장</li>
 *   <li>autoReleaseStep: 자동 발주</li>
 * </ol>
 */
@Configuration
public class MrpJobConfig {

    public static final String JOB_NAME = "mrpJob";

    @Bean
    public Job mrpJob(JobRepository jobRepository, Step grossRequirementStep, Step nettingStep,
            Step autoReleaseStep) {
        return new JobBuilder(JOB_NAME, jobRepository)
                .start(grossRequirementStep)
                .next(nettingStep)
                .next(autoReleaseStep)
                .build();
    }

    @Bean
    public Step grossRequirementStep(JobRepository jobRepository, PlatformTransactionManager transactionManager,
            GrossRequirementTasklet tasklet) {
        return new StepBuilder("grossRequirementStep", jobRepository)
                .tasklet(tasklet, transactionManager)
                .build();
    }

    @Bean
    public Step nettingStep(JobRepository jobRepository, PlatformTransactionManager transactionManager,
            NettingReader nettingReader, NettingProcessor nettingProcessor,
            ItemWriter<NettedRow> nettingWriter, MrpProperties properties) {
        return new StepBuilder("nettingStep", jobRepository)
                .<NettingInput, NettedRow>chunk(properties.chunkSize(), transactionManager)
                .reader(nettingReader)
                .processor(nettingProcessor)
                .writer(nettingWriter)
                .build();
    }

    @Bean
    public Step autoReleaseStep(JobRepository jobRepository, PlatformTransactionManager transactionManager,
            AutoReleaseTasklet tasklet) {
        return new StepBuilder("autoReleaseStep", jobRepository)
                .tasklet(tasklet, transactionManager)
                .build();
    }

    @Bean
    public ItemWriter<NettedRow> nettingWriter(MrpMapper mrpMapper) {
        return chunk -> chunk.forEach(mrpMapper::updateNetted);
    }
}
