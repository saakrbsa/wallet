package com.sample.wallet.repository;

import com.sample.wallet.entity.IdempotencyRecord;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface IdempotencyRecordRepository extends JpaRepository<IdempotencyRecord, String> {

    // H2 locks the row until commit. On a match, only the key itself is written,
    // so a concurrent winner's hash, status and body are never overwritten.
    @Modifying
    @Query(value = """
            MERGE INTO idempotency_records (idempotency_key)
            KEY (idempotency_key) VALUES (:key)
            """, nativeQuery = true)
    void reserve(@Param("key") String key);
}
