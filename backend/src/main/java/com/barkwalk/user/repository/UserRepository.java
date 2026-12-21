package com.barkwalk.user.repository;

import com.barkwalk.common.Role;
import com.barkwalk.user.domain.User;
import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
// Recherche utilisateur par e-mail.

public interface UserRepository extends JpaRepository<User, Long> {
    Optional<User> findByEmailIgnoreCase(String email);

    boolean existsByEmailIgnoreCase(String email);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select u from User u where u.id = :id")
    Optional<User> findByIdForUpdate(@Param("id") Long id);

    @Query("""
            select distinct u from User u
            where u.deleted = false
              and (
                lower(u.email) like lower(concat('%', :q, '%')) escape '!'
                or exists (
                  select 1 from Profile p
                  where p.userId = u.id
                    and (
                      lower(p.firstName) like lower(concat('%', :q, '%')) escape '!'
                      or lower(p.lastName) like lower(concat('%', :q, '%')) escape '!'
                      or lower(coalesce(p.pseudo, '')) like lower(concat('%', :q, '%')) escape '!'
                    )
                )
              )
            order by u.email
            """)
    List<User> searchActive(@Param("q") String q, Pageable pageable);

    @Query("select count(distinct u) from User u join u.roles r where r = :role and u.deleted = false")
    long countActiveByRole(@Param("role") Role role);

    @Query("""
            select distinct u from User u
            join u.roles r
            where r = :role and u.deleted = false and u.enabled = true
            """)
    List<User> findActiveByRole(@Param("role") Role role);
}
