package kr.clubmate.dto;

import kr.clubmate.common.OneOf;
import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.constraints.*;

/** 신고 요청. */
public record ReportRequest(
        @JsonProperty("target_type") @NotNull(message = "신고 대상을 선택해 주세요.") @OneOf(value = {"POST", "CLUB", "USER", "COMMENT"}, message = "신고 대상이 올바르지 않습니다.") String targetType,
        @JsonProperty("target_id") @NotNull(message = "신고 대상을 선택해 주세요.") Long targetId,
        @NotNull(message = "신고 사유를 입력해 주세요.") @Size(min = 5, max = 1000, message = "신고 사유는 5~1000자로 입력해 주세요.") String reason) {}
