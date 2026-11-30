package vn.edu.srp.access.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;
import java.time.Duration;
import vn.edu.srp.access.util.CaTrucClock;

@Configuration
class PatrolConfig {

    /** Khoang du truoc/sau ca de ban giao (spec Q1) — mac dinh 15 phut. */
    @Bean
    CaTrucClock caTrucClock(@Value("${patrol.grace-minutes:15}") long graceMinutes) {
        return new CaTrucClock(Clock.system(CaTrucClock.VN), Duration.ofMinutes(graceMinutes));
    }
}
