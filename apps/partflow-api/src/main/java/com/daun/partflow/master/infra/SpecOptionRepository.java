package com.daun.partflow.master.infra;

import com.daun.partflow.master.domain.SpecOption;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SpecOptionRepository extends JpaRepository<SpecOption, SpecOption.Key> {

    List<SpecOption> findBySpecIdOrderByOptionCode(Long specId);
}
