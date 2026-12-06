package kr.clubmate.demo;

import kr.clubmate.repository.*;

import org.springframework.boot.CommandLineRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.*;

@Component
@Profile("demo")
@org.springframework.core.annotation.Order(2)
public class EquipmentDemoData implements CommandLineRunner {
    private final Db db;
    public EquipmentDemoData(Db db){this.db=db;}
    @Override @Transactional(isolation=Isolation.READ_COMMITTED)
    public void run(String... args) {
        db.one("SELECT lock_key FROM operation_locks WHERE lock_key='DEMO_SEED' FOR UPDATE");
        if(Db.id(db.one("SELECT COUNT(*) n FROM equipment_products"),"n")>0)return;
        add("입문용 배드민턴 라켓 A (시연)","BADMINTON",89000,"가벼운 사용감을 가정한 입문용 라켓의 시연 데이터입니다. 실제 상품 사양이 아닙니다.");
        add("배드민턴 기본 라켓 B (시연)","BADMINTON",59000,"기본 연습을 위한 예시 상품입니다. 실제로 판매되는 상품이 아닙니다.");
        add("테니스 입문 라켓 (시연)","TENNIS",119000,"테니스 입문 장비 추천 화면을 확인하는 가상 상품입니다.");
        add("풋살 연습화 (시연)","FUTSAL",69000,"풋살 장비 예시입니다. 실제 신발 선택은 발 크기와 구장 바닥에 맞춰 확인해야 합니다.");
        add("농구 연습 공 (시연)","BASKETBALL",42000,"농구 장비 추천 화면을 확인하는 가상 상품입니다.");
        add("러닝 기본화 (시연)","RUNNING",79000,"러닝 장비 추천 화면을 확인하는 가상 상품입니다.");
    }
    private void add(String name,String sport,long price,String description){db.insert("INSERT INTO equipment_products(name,sport,level,price,stock,description,merchant,demo) VALUES(?,?,'BEGINNER',?,20,?,'시연용 가상 상점',TRUE)",name,sport,price,description);}
}
