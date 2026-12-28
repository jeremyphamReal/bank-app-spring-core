package binhjeremy.bankappspringcore.repository;

import binhjeremy.bankappspringcore.models.Account;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface AccountRepo extends JpaRepository<Account, Long> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT a FROM Account a WHERE a.username = :username")
    Optional<Account> findByUsernameWithLock(@Param("username") String username);
    Optional<Account> findByUsername(String username);

    /** Id only, so no entity enters the persistence context before it is locked. */
    @Query("SELECT a.id FROM Account a WHERE a.username = :username")
    Optional<Long> findIdByUsername(@Param("username") String username);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT a FROM Account a WHERE a.id = :id")
    Optional<Account> findByIdWithLock(@Param("id") Long id);
}
