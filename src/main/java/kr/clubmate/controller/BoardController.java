package kr.clubmate.controller;

import kr.clubmate.domain.Attachment;
import kr.clubmate.dto.*;
import kr.clubmate.service.BoardService;

import jakarta.validation.Valid;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** 클럽 게시판 API: 글 · 댓글 · 첨부파일 업로드/다운로드. */
@RestController
@RequestMapping("/api")
public class BoardController {
    private final BoardService board;
    public BoardController(BoardService board) { this.board=board; }

    @PostMapping("/clubs/{id}/posts") public Map<String,Object> create(@PathVariable long id,@Valid @RequestBody PostRequest body) { return board.createPost(id,body); }
    @GetMapping("/posts/{id}") public Map<String,Object> detail(@PathVariable long id) { return board.post(id); }
    @DeleteMapping("/posts/{id}") public Map<String,Object> delete(@PathVariable long id) { return board.deletePost(id); }
    @PostMapping("/posts/{id}/comments") public Map<String,Object> comment(@PathVariable long id,@Valid @RequestBody CommentRequest body) { return board.comment(id,body); }
    @DeleteMapping("/comments/{id}") public Map<String,Object> deleteComment(@PathVariable long id) { return board.deleteComment(id); }

    /** 첨부파일 업로드: multipart/form-data 의 "file" 칸으로 받습니다. */
    @PostMapping(value="/posts/{id}/attachments",consumes=MediaType.MULTIPART_FORM_DATA_VALUE)
    public Map<String,Object> upload(@PathVariable long id,@RequestParam("file") MultipartFile file) { return board.upload(id,file); }

    /** 첨부파일 다운로드: 원래 파일 이름(한글 포함)으로 내려받게 Content-Disposition 을 붙입니다. */
    @GetMapping("/attachments/{id}")
    public ResponseEntity<Resource> download(@PathVariable long id) {
        Attachment file=board.download(id);
        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_OCTET_STREAM)
                .contentLength(file.size())
                .header(HttpHeaders.CONTENT_DISPOSITION,ContentDisposition.attachment().filename(file.originalName(),StandardCharsets.UTF_8).build().toString())
                .body(new FileSystemResource(file.path()));
    }
}
