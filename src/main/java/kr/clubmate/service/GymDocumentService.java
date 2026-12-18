package kr.clubmate.service;

import kr.clubmate.domain.*;
import kr.clubmate.repository.*;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.*;
import java.time.*;
import java.util.*;

import static kr.clubmate.service.Access.*;

// 체육관 운영자 사업자등록증 업로드 · 다운로드 (강의 7장 MultipartFile 응용)
@Service
public class GymDocumentService {
    private static final Logger log = LoggerFactory.getLogger(GymDocumentService.class);
    private final Db db; private final Access access; private final Activity activity; private final Clock clock; private final Path uploadDir;

    public GymDocumentService(Db db, Access access, Activity activity, Clock clock, @Value("${clubmate.upload-dir:./uploads}") String uploadDir) {
        this.db = db; this.access = access; this.activity = activity; this.clock = clock;
        this.uploadDir = Path.of(uploadDir).toAbsolutePath().normalize().resolve("licenses");
    }

    /** 화면에 보여 줄 정보만 돌려줍니다. 디스크에 저장된 이름(stored_name)은 밖으로 내보내지 않습니다. */
    public Map<String, Object> summary(long operatorId) {
        return db.maybe("SELECT id,original_name,content_type,size_bytes,created_at FROM gym_operator_documents WHERE operator_id=?", operatorId);
    }

    /**
     * 신청자 본인이 사업자등록증을 올립니다. 이미 올린 것이 있으면 새 파일로 바꿉니다.
     * 승인된 뒤에는 바꿀 수 없습니다(전체 관리자가 확인한 서류가 그대로 남아야 하므로).
     */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Map<String, Object> upload(MultipartFile file) {
        Actor me = access.current();
        var op = db.maybe("SELECT * FROM gym_operators WHERE user_id=? FOR UPDATE", me.id());
        require(op != null, "먼저 사업자 정보를 입력해 운영자 신청을 해 주세요.");
        String status = Db.str(op, "status");
        require(!"APPROVED".equals(status), "승인된 뒤에는 사업자등록증을 바꿀 수 없어요. 전체 관리자에게 문의해 주세요.");
        require(!"SUSPENDED".equals(status), "이용이 정지된 운영자 계정입니다. 전체 관리자에게 문의해 주세요.");
        require(file != null && !file.isEmpty(), "사업자등록증 파일을 선택해 주세요.");
        require(file.getSize() <= BusinessLicense.MAX_BYTES, "사업자등록증은 5MB 이하만 올릴 수 있어요.");
        String name = Attachment.cleanName(file.getOriginalFilename()), ext = Attachment.extension(name);
        require(!name.isBlank() && BusinessLicense.ALLOWED.contains(ext), "사업자등록증은 사진(jpg, png, webp) 또는 PDF 파일만 올릴 수 있어요.");

        long operatorId = Db.id(op, "id");
        String stored = UUID.randomUUID() + "." + ext;
        Path target = uploadDir.resolve(stored);
        try (InputStream in = file.getInputStream()) {
            byte[] head = in.readNBytes(12);
            require(BusinessLicense.contentMatches(ext, head), "파일 내용이 " + ext + " 형식이 아니에요. 사진이나 PDF 원본을 올려 주세요.");
            Files.createDirectories(uploadDir);
            try (InputStream whole = file.getInputStream()) { Files.copy(whole, target); }
        } catch (IOException e) {
            log.error("사업자등록증 저장 실패: operator={} name={}", operatorId, name, e);
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "파일을 저장하지 못했습니다. 잠시 후 다시 시도해 주세요.");
        }
        try {
            var old = db.maybe("SELECT id,stored_name FROM gym_operator_documents WHERE operator_id=?", operatorId);
            if (old != null) db.update("DELETE FROM gym_operator_documents WHERE id=?", Db.id(old, "id"));
            long id = db.insert("INSERT INTO gym_operator_documents(operator_id,original_name,stored_name,content_type,size_bytes,uploaded_by,created_at) VALUES(?,?,?,?,?,?,?)",
                    operatorId, name, stored, BusinessLicense.contentType(ext), file.getSize(), me.id(), LocalDateTime.now(clock));
            // 예전 파일은 DB 커밋이 끝난 뒤에 지웁니다. 중간에 실패해 롤백되면 예전 파일이 그대로 남아야 하니까요.
            if (old != null) afterCommit(() -> deleteQuietly(uploadDir.resolve(Db.str(old, "stored_name"))));
            if ("PENDING".equals(status))
                for (var admin : db.all("SELECT id FROM app_users WHERE platform_admin=TRUE AND enabled=TRUE"))
                    activity.notify(Db.id(admin, "id"), "GYM_OPERATOR_LICENSE", "사업자등록증 제출",
                            Db.str(op, "business_name") + " 님이 사업자등록증을 올렸습니다.", "#/admin");
            log.info("사업자등록증 업로드: operator={} document={} name={} size={}B by={}", operatorId, id, name, file.getSize(), me.id());
            return Map.of("id", id, "original_name", name, "size_bytes", file.getSize());
        } catch (RuntimeException e) {
            deleteQuietly(target);
            throw e;
        }
    }

    /** 다운로드(보기): 신청자 본인과 전체 관리자만 볼 수 있습니다. 개인정보가 담긴 서류라서 다른 사람에게는 403 입니다. */
    public BusinessLicense download(long operatorId) {
        Actor me = access.current();
        var row = db.maybe("SELECT d.*,o.user_id FROM gym_operator_documents d JOIN gym_operators o ON o.id=d.operator_id WHERE d.operator_id=?", operatorId);
        require(row != null, "올라온 사업자등록증이 없어요.");
        forbidden(me.platformAdmin() || Db.id(row, "user_id") == me.id(), "사업자등록증은 신청자 본인과 전체 관리자만 볼 수 있어요.");
        Path path = uploadDir.resolve(Db.str(row, "stored_name")).normalize();
        require(path.startsWith(uploadDir) && Files.isRegularFile(path), "파일을 찾을 수 없습니다.");
        log.info("사업자등록증 열람: operator={} by={}", operatorId, me.id());
        return new BusinessLicense(Db.id(row, "id"), operatorId, Db.str(row, "original_name"), Db.str(row, "content_type"), Db.id(row, "size_bytes"), path);
    }

    private static void afterCommit(Runnable task) {
        if (TransactionSynchronizationManager.isSynchronizationActive())
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override public void afterCommit() { task.run(); }
            });
        else task.run();
    }
    private static void deleteQuietly(Path path) {
        try { Files.deleteIfExists(path); } catch (IOException e) { log.warn("파일 삭제 실패: {}", path.getFileName()); }
    }
}
