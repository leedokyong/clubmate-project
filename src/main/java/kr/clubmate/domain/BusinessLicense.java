package kr.clubmate.domain;

import java.nio.file.Path;
import java.util.Set;

/** 체육관 운영자가 올린 사업자등록증 한 장. 디스크 위치(path)와 사용자가 올린 원래 파일 이름을 함께 가집니다. */
public record BusinessLicense(long id, long operatorId, String originalName, String contentType, long size, Path path) {
    /** 사업자등록증은 사진(jpg, png, webp)이나 PDF 로만 받습니다. */
    public static final Set<String> ALLOWED = Set.of("jpg", "jpeg", "png", "webp", "pdf");
    public static final long MAX_BYTES = 5L * 1024 * 1024;

    /**
     * 확장자만 바꾼 가짜 파일(예: page.html 을 license.png 로 이름만 바꾼 것)을 막기 위해
     * 파일 맨 앞 몇 바이트(매직 넘버)가 확장자와 맞는지 확인합니다.
     */
    public static boolean contentMatches(String ext, byte[] head) {
        return switch (ext) {
            case "jpg", "jpeg" -> starts(head, 0xFF, 0xD8, 0xFF);
            case "png" -> starts(head, 0x89, 'P', 'N', 'G');
            case "pdf" -> starts(head, '%', 'P', 'D', 'F');
            case "webp" -> starts(head, 'R', 'I', 'F', 'F') && head.length >= 12
                    && head[8] == 'W' && head[9] == 'E' && head[10] == 'B' && head[11] == 'P';
            default -> false;
        };
    }
    /** 확장자로 브라우저에 알려 줄 형식. 사용자가 보낸 Content-Type 은 믿지 않습니다. */
    public static String contentType(String ext) {
        return switch (ext) {
            case "jpg", "jpeg" -> "image/jpeg";
            case "png" -> "image/png";
            case "webp" -> "image/webp";
            default -> "application/pdf";
        };
    }
    private static boolean starts(byte[] head, int... expected) {
        if (head.length < expected.length) return false;
        for (int i = 0; i < expected.length; i++) if ((head[i] & 0xFF) != expected[i]) return false;
        return true;
    }
}
