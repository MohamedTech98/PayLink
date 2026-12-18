package com.paylink.accounts.persistence;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface UserRepository extends JpaRepository<UserEntity, UUID> {

    boolean existsByPhone(String phone);

    boolean existsByEmail(String email);

    Optional<UserEntity> findByPhone(String phone);

    List<UserEntity> findByRoleOrderByCreatedAtDesc(String role);

    List<UserEntity> findAllByOrderByCreatedAtDesc();
}
