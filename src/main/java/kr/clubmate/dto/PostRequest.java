package kr.clubmate.dto;

import kr.clubmate.common.OneOf;
import jakarta.validation.constraints.*;

/** 게시글 쓰기 요청. 첨부파일은 글을 만든 뒤 따로 올립니다 (multipart). */
public record PostRequest(
        @OneOf(value = {"GENERAL", "NOTICE"}, message = "글 종류를 다시 선택해 주세요.") String type,
        @NotBlank(message = "제목을 입력해 주세요.") @Size(max = 150, message = "제목은 150자 이내로 입력해 주세요.") String title,
        @NotBlank(message = "내용을 입력해 주세요.") @Size(max = 20000, message = "내용은 20000자 이내로 입력해 주세요.") String body) {}
