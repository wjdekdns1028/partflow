package com.daun.partflow.mrp.infra;

import com.daun.partflow.mrp.domain.MrpRun;
import com.daun.partflow.mrp.domain.MrpRunStatus;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface MrpRunRepository extends JpaRepository<MrpRun, Long> {

    Optional<MrpRun> findByRunNo(String runNo);

    boolean existsByStatus(MrpRunStatus status);

    List<MrpRun> findByStatus(MrpRunStatus status);
}
