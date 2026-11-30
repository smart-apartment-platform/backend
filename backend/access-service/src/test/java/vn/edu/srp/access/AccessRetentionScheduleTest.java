package vn.edu.srp.access;

import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.ScheduledAnnotationBeanPostProcessor;
import org.springframework.scheduling.config.CronTask;
import org.springframework.scheduling.config.ScheduledTask;
import org.springframework.scheduling.config.ScheduledTaskHolder;

import static org.assertj.core.api.Assertions.assertThat;
import vn.edu.srp.access.repository.AccessEventRepository;
import vn.edu.srp.access.service.AccessRetentionService;

/**
 * Chot rang tac vu don nhat ky THUC SU duoc dang ky vao bo lap lich.
 *
 * <p>Ca nay bat mot loai hong khong test nghiep vu nao thay: {@code donNhatKyQuaHan()}
 * dung het moi ca cua AccessRetentionPersistenceTest vi cac ca do goi TAY, con ngoai doi
 * thuc thi khong ai goi no ca — quen {@code @EnableScheduling}, sai bieu thuc cron, hay
 * dat {@code @Scheduled} len mot phuong thuc co kieu tra ve ma bo lap lich tu choi. Bang
 * nhat ky cu am tham phinh mai ma khong co dau hieu gi.
 *
 * <p>Dung AnnotationConfigApplicationContext thay vi @SpringBootTest: chi can dung bo may
 * lap lich that voi dung phuong thuc that, khong can Postgres/Kafka/Mongo/Redis.
 */
class AccessRetentionScheduleTest {

    @Configuration
    @EnableScheduling
    static class CauHinh {
        @Bean
        AccessRetentionService donDep() {
            return new AccessRetentionService(Mockito.mock(AccessEventRepository.class));
        }
    }

    @Test
    void tac_vu_don_nhat_ky_duoc_dang_ky_chay_moi_ngay() {
        try (var ctx = new AnnotationConfigApplicationContext(CauHinh.class)) {
            ScheduledTaskHolder bo = ctx.getBean(ScheduledAnnotationBeanPostProcessor.class);

            assertThat(bo.getScheduledTasks())
                    .extracting(ScheduledTask::getTask)
                    .filteredOn(CronTask.class::isInstance)
                    .extracting(t -> ((CronTask) t).getExpression())
                    // 3h30 sang gio Viet Nam, moi ngay dung mot lan.
                    .containsExactly("0 30 3 * * *");
        }
    }

    @Test
    void ung_dung_da_bat_EnableScheduling() {
        // Bo annotation nay khoi AccessServiceApplication la tac vu tren im lang khong chay
        // nua, va khong co test nghiep vu nao do duoc.
        assertThat(AccessServiceApplication.class.isAnnotationPresent(EnableScheduling.class))
                .isTrue();
    }
}
