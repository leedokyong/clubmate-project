package kr.clubmate.dto;

import kr.clubmate.common.OneOf;
import jakarta.validation.constraints.*;

/** 회원가입 요청. 형식 검사는 @Valid 가, 닉네임 · 이메일 중복 같은 업무 규칙은 서비스가 맡습니다. */
public record RegisterRequest(
        @NotBlank(message = "닉네임을 입력해 주세요.") String name,
        @NotBlank(message = "이메일을 입력해 주세요.") @Size(max = 254, message = "이메일이 너무 깁니다.") String email,
        @NotNull(message = "비밀번호를 입력해 주세요.") @Size(min = 10, max = 72, message = "비밀번호는 10~72자로 입력해 주세요.") String password,
        @Size(max = 100, message = "활동 지역은 100자 이내로 입력해 주세요.") String region,
        @OneOf(value = {"", "MALE", "FEMALE"}, message = "성별 값이 올바르지 않습니다.") String gender) {}
