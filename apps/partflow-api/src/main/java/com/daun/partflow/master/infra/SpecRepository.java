package com.daun.partflow.master.infra;

import com.daun.partflow.master.domain.Spec;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SpecRepository extends JpaRepository<Spec, Long> {

    Optional<Spec> findBySpecCode(String specCode);
}
