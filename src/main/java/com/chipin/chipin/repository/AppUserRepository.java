package com.chipin.chipin.repository;

import com.chipin.chipin.model.AppUser;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.Optional;

public interface AppUserRepository extends JpaRepository<AppUser, Long> {
    Optional<AppUser> findByGmailIgnoreCase(String gmail);
    Optional<AppUser> findByUsernameIgnoreCase(String username);
    Optional<AppUser> findByDisplayNameIgnoreCase(String displayName);
    boolean existsByGmailIgnoreCase(String gmail);
    boolean existsByUsernameIgnoreCase(String username);
    boolean existsByDisplayNameIgnoreCase(String displayName);

}