package kr.clubmate.domain;

import java.nio.file.Path;

/** 게시글 첨부파일 한 개. 디스크에 저장된 위치(path)와 사용자가 올린 원래 파일 이름(originalName)을 함께 가집니다. */
public record Attachment(long id, long postId, String originalName, String contentType, long size, Path path) {
    /** 업로드를 허용하는 확장자. 실행 파일 · HTML · SVG 처럼 브라우저에서 위험할 수 있는 형식은 받지 않습니다. */
    public static final java.util.Set<String> ALLOWED = java.util.Set.of("jpg", "jpeg", "png", "gif", "webp", "pdf", "txt", "hwp", "hwpx", "docx", "xlsx", "pptx", "zip");
    public static final long MAX_BYTES = 5L * 1024 * 1024;
    public static final int MAX_PER_POST = 3;

    /** "C:\\fakepath\\회의록.pdf" 같은 값에서 경로를 떼고, 제어 문자를 지운 이름만 남깁니다. */
    public static String cleanName(String raw) {
        String name = raw == null ? "" : raw.replace('\\', '/');
        name = name.substring(name.lastIndexOf('/') + 1).replaceAll("[\\p{Cntrl}\"]", "").trim();
        return name.length() > 200 ? name.substring(name.length() - 200) : name;
    }
    /** 소문자 확장자. 없으면 빈 문자열. */
    public static String extension(String name) {
        int dot = name.lastIndexOf('.');
        return dot < 0 ? "" : name.substring(dot + 1).toLowerCase(java.util.Locale.ROOT);
    }
}
