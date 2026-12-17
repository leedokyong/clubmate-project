package kr.clubmate.dto;

import jakarta.validation.constraints.*;

/** 댓글 쓰기 요청. */
public record CommentRequest(
        @NotBlank(message = "댓글 내용을 입력해 주세요.") @Size(max = 2000, message = "댓글은 2000자 이내로 입력해 주세요.") String body) {}
