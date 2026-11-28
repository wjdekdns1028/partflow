package com.daun.partflow.bom.api;

import com.daun.partflow.bom.application.BomQueryService;
import com.daun.partflow.bom.application.BomService;
import jakarta.validation.Valid;
import java.time.LocalDate;
import java.util.List;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/boms")
public class BomController {

    private final BomService bomService;
    private final BomQueryService bomQueryService;

    public BomController(BomService bomService, BomQueryService bomQueryService) {
        this.bomService = bomService;
        this.bomQueryService = bomQueryService;
    }

    /** 정전개. spec을 안 주면 모든 옵션을 포함하고, date를 안 주면 업무 시각의 오늘이다. */
    @GetMapping("/{itemCode}/explode")
    public ExplodeNode explode(@PathVariable String itemCode,
            @RequestParam(required = false) String spec,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        return bomQueryService.explode(itemCode, spec, date);
    }

    /** 역전개. 같은 품목이 여러 경로로 쓰이면 경로마다 한 행을 준다. */
    @GetMapping("/{itemCode}/where-used")
    public List<WhereUsedResponse> whereUsed(@PathVariable String itemCode) {
        return bomQueryService.whereUsed(itemCode);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public BomResponse create(@Valid @RequestBody BomCreateRequest request) {
        return bomService.create(request);
    }

    @PutMapping("/{id}")
    public BomResponse update(@PathVariable Long id, @Valid @RequestBody BomUpdateRequest request) {
        return bomService.update(id, request);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable Long id) {
        bomService.delete(id);
    }
}
