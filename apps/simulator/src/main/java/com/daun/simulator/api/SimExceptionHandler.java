package com.daun.simulator.api;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import com.daun.simulator.client.PartflowUnavailableException;

@RestControllerAdvice
public class SimExceptionHandler {

    @ExceptionHandler({IllegalArgumentException.class, HttpMessageNotReadableException.class})
    public ResponseEntity<SimErrorResponse> badRequest(Exception e) {
        String message = e instanceof IllegalArgumentException ? e.getMessage() : "요청 본문을 읽을 수 없습니다";
        return ResponseEntity.badRequest().body(SimErrorResponse.of("VALIDATION_FAILED", message));
    }

    @ExceptionHandler(SimApiException.class)
    public ResponseEntity<SimErrorResponse> api(SimApiException e) {
        return ResponseEntity.status(e.status()).body(SimErrorResponse.of(e.code(), e.getMessage()));
    }

    @ExceptionHandler(IllegalStateException.class)
    public ResponseEntity<SimErrorResponse> notReady(IllegalStateException e) {
        return ResponseEntity.status(HttpStatus.CONFLICT).body(SimErrorResponse.of("NOT_INITIALIZED", e.getMessage()));
    }

    @ExceptionHandler(PartflowUnavailableException.class)
    public ResponseEntity<SimErrorResponse> unavailable(PartflowUnavailableException e) {
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                .body(SimErrorResponse.of("PARTFLOW_UNAVAILABLE", e.getMessage()));
    }
}
