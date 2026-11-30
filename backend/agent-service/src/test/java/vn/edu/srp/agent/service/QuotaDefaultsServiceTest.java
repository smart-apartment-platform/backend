package vn.edu.srp.agent.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import java.util.Set;

import org.junit.jupiter.api.Test;
import org.springframework.jdbc.CannotGetJdbcConnectionException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowCallbackHandler;
import vn.edu.srp.agent.config.QuotaProperties;
import vn.edu.srp.agent.config.QuotaProperties.Limits;
import vn.edu.srp.agent.config.QuotaProperties.Quota;

class QuotaDefaultsServiceTest {

    @Test
    void dbLoiThiDungYmlVaKhongNemLoiVaCoDem() {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        doThrow(new CannotGetJdbcConnectionException("down")).when(jdbc).query(anyString(), any(RowCallbackHandler.class));
        QuotaProperties p = new QuotaProperties(new Limits(10, 50, 50_000), new Limits(20, 200, 200_000));
        new QuotaDefaultsService(jdbc, p);

        assertThat(p.effective(Set.of("RESIDENT"), null, null)).isEqualTo(new Quota(10, 50, 50_000, "ROLE"));
        assertThat(p.effective(Set.of("SECURITY"), null, null)).isEqualTo(new Quota(20, 200, 200_000, "ROLE"));
        verify(jdbc, times(1)).query(anyString(), any(RowCallbackHandler.class));
    }
}
