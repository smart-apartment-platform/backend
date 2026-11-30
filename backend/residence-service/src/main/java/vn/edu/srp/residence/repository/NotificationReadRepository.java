package vn.edu.srp.residence.repository;

import org.springframework.data.jpa.repository.JpaRepository;

import vn.edu.srp.residence.entity.NotificationRead;

public interface NotificationReadRepository extends JpaRepository<NotificationRead, NotificationRead.Key> {
}
