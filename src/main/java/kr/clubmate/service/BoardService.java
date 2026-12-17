package kr.clubmate.service;

import kr.clubmate.domain.*;
import kr.clubmate.repository.*;
import kr.clubmate.common.*;
import kr.clubmate.dto.*;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.*;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import java.time.*;
import java.util.*;
/** 클럽 게시판: 글 · 댓글 · 첨부파일. */
@Service
public class BoardService {
    private static final Logger log=LoggerFactory.getLogger(BoardService.class);
    private final Db db; private final Access access; private final Activity activity; private final Clock clock; private final Path uploadDir;
    public BoardService(Db db,Access access,Activity activity,Clock clock,@Value("${clubmate.upload-dir:./uploads}") String uploadDir) {
        this.db=db;this.access=access;this.activity=activity;this.clock=clock;this.uploadDir=Path.of(uploadDir).toAbsolutePath().normalize();
    }
    @Transactional(isolation=Isolation.READ_COMMITTED)
    public Map<String,Object> createPost(long id,PostRequest b) {
        Actor a=access.current();var club=access.lockClub(id);access.member(id,a);String type=Input.or(b.type(),"GENERAL");
        // 게시판은 운영진이 관리합니다. 공지는 항상 운영진만, 일반 글은 운영진이 '모든 멤버'로 열어 둔 경우에만 멤버가 쓸 수 있습니다.
        if("NOTICE".equals(type)||!"MEMBERS".equals(Db.str(club,"board_policy"))) access.staff(id,a);
        String title=Input.clean(b.title());long post=db.insert("INSERT INTO posts(club_id,user_id,type,title,body,created_at) VALUES(?,?,?,?,?,?)",id,a.id(),type,title,Input.clean(b.body()),LocalDateTime.now(clock));
        if("NOTICE".equals(type)) for(var m:db.all("SELECT user_id FROM memberships WHERE club_id=? AND status='ACTIVE'",id)) activity.notify(Db.id(m,"user_id"),"NOTICE",title,"클럽 새 공지를 확인해 주세요.","#/clubs/"+id);
        log.info("게시글 작성: club={} post={} user={} type={}",id,post,a.id(),type);
        return Map.of("id",post);
    }
    public Map<String,Object> post(long id) {
        var p=db.one("SELECT p.*,u.name AS user_name FROM posts p JOIN app_users u ON u.id=p.user_id WHERE p.id=? AND p.deleted=FALSE",id);access.member(Db.id(p,"club_id"),access.current());
        return Map.of("post",p,"attachments",attachments(id),"comments",db.all("SELECT c.*,u.name AS user_name FROM comments c JOIN app_users u ON u.id=c.user_id WHERE c.post_id=? AND c.deleted=FALSE ORDER BY c.id",id));
    }
    @Transactional(isolation=Isolation.READ_COMMITTED) public Map<String,Object> comment(long id,CommentRequest b) {
        Actor a=access.current();var p=lockedPost(id);access.member(Db.id(p,"club_id"),a);
        return Map.of("id",db.insert("INSERT INTO comments(post_id,user_id,body,created_at) VALUES(?,?,?,?)",id,a.id(),Input.clean(b.body()),LocalDateTime.now(clock)));
    }
    @Transactional(isolation=Isolation.READ_COMMITTED) public Map<String,Object> deletePost(long id) {
        Actor a=access.current();var p=lockedPost(id);long club=Db.id(p,"club_id");
        if(!a.platformAdmin()&&Db.id(p,"user_id")!=a.id()) access.staff(club,a);
        db.update("UPDATE posts SET deleted=TRUE WHERE id=?",id);activity.audit(club,a,"POST_DELETED","post:"+id,"게시글 숨김·삭제 처리");
        log.info("게시글 삭제: club={} post={} by={}",club,id,a.id());return Map.of("ok",true);
    }
    @Transactional(isolation=Isolation.READ_COMMITTED) public Map<String,Object> deleteComment(long id) {
        Actor a=access.current();var location=db.one("SELECT p.club_id FROM comments c JOIN posts p ON p.id=c.post_id WHERE c.id=?",id);access.lockClub(Db.id(location,"club_id"));
        var c=db.one("SELECT c.*,p.club_id FROM comments c JOIN posts p ON p.id=c.post_id WHERE c.id=? AND c.deleted=FALSE FOR UPDATE",id);long club=Db.id(c,"club_id");
        if(!a.platformAdmin()&&Db.id(c,"user_id")!=a.id()) access.staff(club,a);
        db.update("UPDATE comments SET deleted=TRUE WHERE id=?",id);activity.audit(club,a,"COMMENT_DELETED","comment:"+id,"댓글 숨김·삭제 처리");return Map.of("ok",true);
    }
    public Map<String,Object> lockedPost(long postId) {
        var location=db.one("SELECT club_id FROM posts WHERE id=?",postId);
        access.lockClub(Db.id(location,"club_id"));
        return db.one("SELECT * FROM posts WHERE id=? AND deleted=FALSE FOR UPDATE",postId);
    }

    // ───────────── 첨부파일 (강의 7장: MultipartFile 업로드 · 다운로드) ─────────────

    public List<Map<String,Object>> attachments(long postId) {
        return db.all("SELECT id,original_name,content_type,size_bytes,created_at FROM post_attachments WHERE post_id=? ORDER BY id",postId);
    }

    /** 글쓴이(또는 운영진)가 자기 글에 파일을 붙입니다. 파일은 서버 폴더에 임의 이름으로 저장하고, DB에는 원래 이름과 위치만 남깁니다. */
    @Transactional(isolation=Isolation.READ_COMMITTED)
    public Map<String,Object> upload(long postId,MultipartFile file) {
        Actor a=access.current();var p=lockedPost(postId);long club=Db.id(p,"club_id");
        access.member(club,a);
        if(Db.id(p,"user_id")!=a.id()) access.staff(club,a);
        Access.require(file!=null&&!file.isEmpty(),"첨부할 파일을 선택해 주세요.");
        Access.require(file.getSize()<=Attachment.MAX_BYTES,"첨부파일은 5MB 이하만 올릴 수 있습니다.");
        String name=Attachment.cleanName(file.getOriginalFilename()),ext=Attachment.extension(name);
        Access.require(!name.isBlank()&&Attachment.ALLOWED.contains(ext),"이미지 · PDF · 문서(hwp, docx, xlsx, pptx, txt) · zip 파일만 올릴 수 있습니다.");
        long count=Db.id(db.one("SELECT COUNT(*) AS n FROM post_attachments WHERE post_id=?",postId),"n");
        Access.require(count<Attachment.MAX_PER_POST,"첨부파일은 글 하나에 "+Attachment.MAX_PER_POST+"개까지 올릴 수 있습니다.");
        String stored=UUID.randomUUID()+"."+ext;Path target=uploadDir.resolve(stored);
        try(InputStream in=file.getInputStream()) {
            Files.createDirectories(uploadDir);Files.copy(in,target);
        } catch(IOException e) {
            log.error("첨부파일 저장 실패: post={} name={}",postId,name,e);
            throw new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.INTERNAL_SERVER_ERROR,"파일을 저장하지 못했습니다. 잠시 후 다시 시도해 주세요.");
        }
        try {
            String type=org.springframework.http.MediaTypeFactory.getMediaType(name).map(Object::toString).orElse("application/octet-stream");
            long id=db.insert("INSERT INTO post_attachments(post_id,original_name,stored_name,content_type,size_bytes,uploaded_by,created_at) VALUES(?,?,?,?,?,?,?)",postId,name,stored,type,file.getSize(),a.id(),LocalDateTime.now(clock));
            log.info("첨부파일 업로드: post={} attachment={} name={} size={}B by={}",postId,id,name,file.getSize(),a.id());
            return Map.of("id",id,"original_name",name,"size_bytes",file.getSize());
        } catch(RuntimeException e) {
            try { Files.deleteIfExists(target); } catch(IOException ignored) {}
            throw e;
        }
    }

    /** 다운로드: 그 클럽 멤버만 받을 수 있습니다. 삭제된 글의 첨부파일은 받을 수 없습니다. */
    public Attachment download(long attachmentId) {
        var row=db.one("SELECT a.*,p.club_id FROM post_attachments a JOIN posts p ON p.id=a.post_id WHERE a.id=? AND p.deleted=FALSE",attachmentId);
        access.member(Db.id(row,"club_id"),access.current());
        Path path=uploadDir.resolve(Db.str(row,"stored_name")).normalize();
        Access.require(path.startsWith(uploadDir)&&Files.isRegularFile(path),"파일을 찾을 수 없습니다.");
        return new Attachment(attachmentId,Db.id(row,"post_id"),Db.str(row,"original_name"),Db.str(row,"content_type"),Db.id(row,"size_bytes"),path);
    }
}
