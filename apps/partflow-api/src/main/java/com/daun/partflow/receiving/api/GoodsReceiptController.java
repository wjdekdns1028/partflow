package com.daun.partflow.receiving.api;

import com.daun.partflow.receiving.application.GoodsReceiptService;
import com.daun.partflow.receiving.application.GoodsReceiptService.Received;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/goods-receipts")
public class GoodsReceiptController {

    private final GoodsReceiptService goodsReceiptService;

    public GoodsReceiptController(GoodsReceiptService goodsReceiptService) {
        this.goodsReceiptService = goodsReceiptService;
    }

    /** 입고. 새로 처리하면 201, 같은 deliveryNo의 재요청이면 200과 처음과 같은 본문. */
    @PostMapping
    public ResponseEntity<GoodsReceiptResponse> receive(@Valid @RequestBody GoodsReceiptRequest request) {
        Received result = goodsReceiptService.receive(request);
        return ResponseEntity.status(result.created() ? HttpStatus.CREATED : HttpStatus.OK).body(result.receipt());
    }
}
