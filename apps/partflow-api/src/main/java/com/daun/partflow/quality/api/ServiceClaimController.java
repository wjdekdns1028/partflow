package com.daun.partflow.quality.api;

import com.daun.partflow.quality.application.ServiceClaimService;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class ServiceClaimController {

    private final ServiceClaimService serviceClaimService;

    public ServiceClaimController(ServiceClaimService serviceClaimService) {
        this.serviceClaimService = serviceClaimService;
    }

    @PostMapping("/api/service-claims")
    @ResponseStatus(HttpStatus.CREATED)
    public ServiceClaimResponse register(@Valid @RequestBody ServiceClaimRequest request) {
        return serviceClaimService.register(request);
    }

    /** 최근 168시간 클레임이 3건 이상이고 품질 이슈 이력이 없는 LOT. 품질 담당자가 정각마다 조회한다. */
    @GetMapping("/api/quality/suspects")
    public List<SuspectResponse> suspects() {
        return serviceClaimService.suspects();
    }
}
