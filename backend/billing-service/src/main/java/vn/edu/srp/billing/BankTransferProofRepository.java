package vn.edu.srp.billing;

import org.springframework.data.jpa.repository.JpaRepository;
import java.util.UUID;

interface BankTransferProofRepository extends JpaRepository<BankTransferProof, UUID> {}
