package com.daun.simulator.engine;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HashMap;
import java.util.Map;
import java.util.Random;

/**
 * 에이전트별 난수(FR-SIM-04). 시드는 "마스터 시드|에이전트 이름"의 SHA-256 앞 8바이트다.
 * 에이전트마다 난수열이 따로라서, 한 에이전트가 난수를 더 쓰거나 덜 써도 다른 에이전트의 흐름은 그대로다.
 * 단순 덧셈이나 XOR로 파생하지 않는 이유: (시드, 이름) 조합이 달라도 같은 시드가 나올 수 있다.
 */
public class AgentRandoms {

    private final long masterSeed;
    private final Map<String, Random> randoms = new HashMap<>();

    public AgentRandoms(long masterSeed) {
        this.masterSeed = masterSeed;
    }

    /** 그 에이전트의 난수. 같은 이름으로 여러 번 불러도 같은 난수열을 이어서 준다. */
    public Random of(String agentName) {
        return randoms.computeIfAbsent(agentName, name -> new Random(derive(masterSeed, name)));
    }

    static long derive(long masterSeed, String agentName) {
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256")
                    .digest((masterSeed + "|" + agentName).getBytes(StandardCharsets.UTF_8));
            return ByteBuffer.wrap(hash).getLong();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256을 쓸 수 없습니다", e);
        }
    }
}
