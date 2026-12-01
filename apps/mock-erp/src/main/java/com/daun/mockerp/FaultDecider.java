package com.daun.mockerp;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;

/**
 * 어떤 요청이 실패할지 정한다. 요청이 도착한 순서가 아니라 전표 기준이다:
 * hash(시드, 멱등키, 그 키의 시도 번호)를 0~1 값으로 바꿔 failRate보다 작으면 실패.
 *
 * <p>입력이 같으면 결과가 항상 같다. 그래서 여러 요청이 병렬로 들어와 도착 순서가 달라져도,
 * 같은 시드면 같은 전표가 같은 시도에서 실패한다.
 */
public final class FaultDecider {

    private FaultDecider() {
    }

    public static boolean shouldFail(long seed, String idempotencyKey, int attempt, double failRate) {
        return failRate > 0.0 && uniform(seed, idempotencyKey, attempt) < failRate;
    }

    /** (seed, key, attempt)에서 정해지는 0 이상 1 미만의 값. */
    static double uniform(long seed, String idempotencyKey, int attempt) {
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256")
                    .digest((seed + "|" + idempotencyKey + "|" + attempt).getBytes(StandardCharsets.UTF_8));
            long bits = ByteBuffer.wrap(hash).getLong() >>> 11;   // 상위 53비트
            return bits / (double) (1L << 53);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
