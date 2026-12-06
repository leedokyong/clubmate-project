package kr.clubmate.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;

@Component
@ConditionalOnProperty(prefix="clubmate",name="scheduling-enabled",havingValue="true",matchIfMissing=true)
public class ScheduleJobs {
    private static final Logger log=LoggerFactory.getLogger(ScheduleJobs.class);
    private final EventService events;
    public ScheduleJobs(EventService events) { this.events=events; }
    @Scheduled(cron="0 10 * * * *",zone="Asia/Seoul")
    public void recurringEvents() { try { events.generateRecurrences(); } catch(RuntimeException e) { log.error("정기 일정 생성 실패",e); } }
    @Scheduled(cron="0 */10 * * * *",zone="Asia/Seoul")
    public void paymentReminders() { try { events.sendPaymentReminders(); } catch(RuntimeException e) { log.error("입금 리마인드 전송 실패",e); } }
}
