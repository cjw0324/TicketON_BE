package org.codenbug.user.domain.user.repository;

import java.util.Optional;

import org.codenbug.user.domain.user.entity.User;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface UserRepository extends JpaRepository<User, Long> {

	Optional<User> findByGoogleSub(String googleSub);

	Optional<User> findByEmail(String email);

	boolean existsByEmail(String email);
}
