package com.daun.partflow.common;

import static org.assertj.core.api.Assertions.assertThat;

import com.daun.partflow.common.error.ErrorResponse;
import com.daun.partflow.common.error.GlobalExceptionHandler;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

class GlobalExceptionHandlerTest {

    @Test
    void 예상_못_한_오류의_응답에는_예외_메시지와_스택이_없다() {
        RuntimeException cause = new RuntimeException(
                "Duplicate entry 'x' for key 'item.item_code' at com.daun.partflow.Secret.method(Secret.java:42)");

        ResponseEntity<ErrorResponse> response = new GlobalExceptionHandler().handleUnexpected(cause);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.INTERNAL_SERVER_ERROR);
        ErrorResponse body = response.getBody();
        assertThat(body.code()).isEqualTo("INTERNAL_ERROR");
        assertThat(body.message()).isEqualTo("서버 오류가 발생했습니다");
        assertThat(body.details()).isEmpty();
        assertThat(body.toString()).doesNotContain("Duplicate entry", "Secret.java", "RuntimeException");
    }
}
