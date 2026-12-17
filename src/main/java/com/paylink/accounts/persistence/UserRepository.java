package com.paylink.accounts.persistence;

import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface UserRepository extends JpaRepository<UserEntity, UUID> {

    boolean existsByPhone(String phone);

    boolean existsByEmail(String email);
}
