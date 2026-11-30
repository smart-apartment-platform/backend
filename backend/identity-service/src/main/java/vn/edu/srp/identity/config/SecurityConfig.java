package vn.edu.srp.identity.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;

@Configuration
@EnableWebSecurity
public class SecurityConfig {

    /**
     * Muc 9.1 (va nguyen tac 5 o muc 3.2): xac thuc tap trung tai gateway — gateway
     * verify JWT mot lan roi chuyen claims xuong qua header X-User-Id / X-Roles. Cac
     * dich vu phia sau TIN TUONG gateway nen identity-service khong chan request nao.
     *
     * !!! CANH BAO: dieu nay chi an toan khi container identity-service KHONG publish
     * port ra ngoai — chi gateway nam tren mang public cua Docker (muc 9.1). Neu port
     * bi mo ra ngoai thi bat ky ai cung goi thang duoc /auth/me voi header tu che.
     */
    @Bean
    SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        return http
                .csrf(AbstractHttpConfigurer::disable)          // API thuan token, khong dung cookie phien
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(a -> a.anyRequest().permitAll())
                .httpBasic(AbstractHttpConfigurer::disable)
                .formLogin(AbstractHttpConfigurer::disable)
                .build();
    }

    @Bean
    PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }
}
