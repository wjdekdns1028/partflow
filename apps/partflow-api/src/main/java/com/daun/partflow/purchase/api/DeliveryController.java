package com.daun.partflow.purchase.api;

import com.daun.partflow.purchase.application.DeliveryService;
import com.daun.partflow.purchase.application.DeliveryService.Registered;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/deliveries")
public class DeliveryController {

    private final DeliveryService deliveryService;

    public DeliveryController(DeliveryService deliveryService) {
        this.deliveryService = deliveryService;
    }

    /** 납품 등록. 새로 등록하면 201, 같은 deliveryNo의 재요청이면 200(기존 건). */
    @PostMapping
    public ResponseEntity<DeliveryResponse> register(@Valid @RequestBody DeliveryRequest request) {
        Registered result = deliveryService.register(request);
        return ResponseEntity.status(result.created() ? HttpStatus.CREATED : HttpStatus.OK).body(result.delivery());
    }

    @PostMapping("/{deliveryNo}/delay")
    public DeliveryResponse delay(@PathVariable String deliveryNo, @Valid @RequestBody DeliveryDelayRequest request) {
        return deliveryService.delay(deliveryNo, request.newEta());
    }
}
