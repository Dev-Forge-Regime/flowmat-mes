package org.myweb.flowmat.mes.global;

import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;

/** The errors the API answers with. Messages are shown to people on the shop floor, so they are in Korean. */
@Getter
@RequiredArgsConstructor
public enum ErrorCode {
    BAD_REQUEST(HttpStatus.BAD_REQUEST, "요청이 올바르지 않습니다."),
    NOT_FOUND(HttpStatus.NOT_FOUND, "찾을 수 없습니다."),
    UNAUTHORIZED(HttpStatus.UNAUTHORIZED, "로그인이 필요합니다."),
    FORBIDDEN(HttpStatus.FORBIDDEN, "권한이 없습니다."),
    CONFLICT(HttpStatus.CONFLICT, "다른 사람이 먼저 바꿨습니다. 새로 고친 뒤 다시 해 주세요."),
    INTERNAL_ERROR(HttpStatus.INTERNAL_SERVER_ERROR, "서버에 문제가 생겼습니다."),
    /** FlowMat, which this service asks who the caller is, did not answer as expected. */
    BAD_GATEWAY(HttpStatus.BAD_GATEWAY, "FlowMat이 답하지 않습니다. 잠시 뒤 다시 해 주세요.");

    private final HttpStatus status;
    private final String message;
}
