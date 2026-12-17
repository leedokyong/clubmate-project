package kr.clubmate.dto;

import kr.clubmate.common.OneOf;
import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.constraints.*;

/** 클럽 만들기 요청. */
public record ClubRequest(
        @NotBlank(message = "클럽명을 입력해 주세요.") String name,
        @OneOf(value = {"BADMINTON", "FUTSAL", "TENNIS", "BASKETBALL", "RUNNING", "VOLLEYBALL", "OTHER"}, message = "종목을 다시 선택해 주세요.") String sport,
        @NotBlank(message = "활동 지역을 입력해 주세요.") @Size(max = 100, message = "활동 지역은 100자 이내로 입력해 주세요.") String region,
        @Size(max = 3000, message = "클럽 소개는 3000자 이내로 입력해 주세요.") String description,
        @Size(max = 200, message = "운동 장소는 200자 이내로 입력해 주세요.") String venue,
        @NotBlank(message = "주소를 입력해 주세요.") @Size(max = 200, message = "주소는 200자 이내로 입력해 주세요.") String address,
        @DecimalMin(value = "-90", message = "위도·경도 범위를 확인해 주세요.") @DecimalMax(value = "90", message = "위도·경도 범위를 확인해 주세요.") Double latitude,
        @DecimalMin(value = "-180", message = "위도·경도 범위를 확인해 주세요.") @DecimalMax(value = "180", message = "위도·경도 범위를 확인해 주세요.") Double longitude,
        @OneOf(value = {"PUBLIC", "PRIVATE"}, message = "공개 범위를 다시 선택해 주세요.") String visibility,
        @JsonProperty("join_policy") @OneOf(value = {"OPEN", "APPROVAL"}, message = "가입 방식을 다시 선택해 주세요.") String joinPolicy,
        @JsonProperty("bank_name") @Size(max = 40, message = "은행명은 40자 이내로 입력해 주세요.") String bankName,
        @JsonProperty("bank_account") @Size(max = 100, message = "계좌번호는 100자 이내로 입력해 주세요.") String bankAccount,
        @JsonProperty("bank_holder") @Size(max = 60, message = "예금주는 60자 이내로 입력해 주세요.") String bankHolder) {}
