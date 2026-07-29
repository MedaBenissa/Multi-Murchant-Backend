package com.platform.name.Persistence.Entity;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface UserRepository extends JpaRepository<UserEntity, Long> {
    Optional<UserEntity> findByAuthProviderId(String authProviderId);

    boolean existsByAuthProviderId(String authProviderId);
}
