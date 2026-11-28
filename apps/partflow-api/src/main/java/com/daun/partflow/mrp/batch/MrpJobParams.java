package com.daun.partflow.mrp.batch;

/** mrpJob의 JobParameter 이름. */
public final class MrpJobParams {

    public static final String RUN_NO = "runNo";
    public static final String RUN_ID = "runId";
    public static final String BASE_AT = "baseAt";
    /** 재시도마다 달라지는 값. 같은 runNo라도 새 배치 실행으로 등록되게 한다. */
    public static final String LAUNCH_ID = "launchId";

    private MrpJobParams() {
    }
}
