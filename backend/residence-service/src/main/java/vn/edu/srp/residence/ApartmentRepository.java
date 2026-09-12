package vn.edu.srp.residence;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;
import java.util.Optional;

public interface ApartmentRepository extends JpaRepository<Apartment, UUID> {

    Page<Apartment> findAllBy(Pageable pageable);

    boolean existsByCode(String code);

    Optional<Apartment> findByCode(String code);
}
