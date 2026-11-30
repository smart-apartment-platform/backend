package vn.edu.srp.billing.repository;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;
import vn.edu.srp.billing.entity.PaymentIpnLog;

public interface PaymentIpnLogRepository extends JpaRepository<PaymentIpnLog, UUID> {
}
