package vn.edu.srp.residence.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import vn.edu.srp.residence.entity.ProcessedEvent;

public interface ProcessedEventRepository extends JpaRepository<ProcessedEvent, String> {
}
