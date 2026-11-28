package com.daun.partflow.clock.api;

import com.daun.partflow.clock.domain.BusinessClock;
import com.daun.partflow.common.error.ErrorCode;
import com.daun.partflow.common.error.ErrorResponse;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.time.format.DateTimeParseException;
import java.util.Map;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * X-Sim-Time 헤더(가상 시각)로 업무 시계를 전진시킨다(FR-CLK-04).
 * 시뮬레이터의 모든 호출에 붙는다. 현재보다 이른 값은 무시하고, 형식이 틀리면 400이다.
 */
@Component
public class SimTimeFilter extends OncePerRequestFilter {

    public static final String HEADER = "X-Sim-Time";

    private final BusinessClock businessClock;
    private final ObjectMapper objectMapper;

    public SimTimeFilter(BusinessClock businessClock, ObjectMapper objectMapper) {
        this.businessClock = businessClock;
        this.objectMapper = objectMapper;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String header = request.getHeader(HEADER);
        if (header != null && !header.isBlank()) {
            LocalDateTime simTime;
            try {
                simTime = LocalDateTime.parse(header.trim());
            } catch (DateTimeParseException e) {
                reject(response);
                return;
            }
            businessClock.advanceTo(simTime);
        }
        chain.doFilter(request, response);
    }

    /** 필터는 컨트롤러 밖이라 GlobalExceptionHandler를 거치지 않는다. 같은 형식으로 직접 응답한다. */
    private void reject(HttpServletResponse response) throws IOException {
        ErrorCode code = ErrorCode.VALIDATION_FAILED;
        response.setStatus(code.status().value());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        objectMapper.writeValue(response.getWriter(), new ErrorResponse(code.name(), code.defaultMessage(),
                Map.of("fields", Map.of(HEADER, "형식이 올바르지 않습니다(예: 2026-12-02T09:00:00)"))));
    }
}
