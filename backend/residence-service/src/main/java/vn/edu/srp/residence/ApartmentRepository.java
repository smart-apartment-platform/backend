package vn.edu.srp.residence;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface ApartmentRepository extends JpaRepository<Apartment, UUID> {

    List<Apartment> findAllByOrderByCodeAsc();

    boolean existsByCode(String code);
}
